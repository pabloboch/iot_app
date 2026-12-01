# Plan de Contingencia y Continuidad Operativa

**Proyecto:** SafeHome IoT — Sistema de alarma con ESP32 + Firebase + App Android
**Criterio:** 3.1.4.28 — *Implementa un plan de contingencia y continuidad operativa en caso de fallas en la comunicación entre la aplicación móvil y los sensores.*

---

## 1. Alcance y objetivo

Este documento describe cómo el sistema **detecta, responde y se recupera** ante fallas en el canal de comunicación entre la aplicación móvil y los sensores (ESP32 + PIR).

El objetivo de continuidad operativa es concreto: **la alarma debe seguir protegiendo la casa aunque la app, el Wi-Fi o Firebase fallen**. La nube es un canal de *notificación y control*, nunca un requisito para que suene la sirena.

## 2. Arquitectura de comunicación

```
  ┌──────────────┐   PIR (GPIO)    ┌─────────────────────┐
  │  Sensor PIR  ├────────────────►│                     │
  │  Sensor PIR  │                 │   ESP32 (2 cores)   │
  └──────────────┘                 │                     │
                                   │ Core 1: hardware    │──► Buzzer (sirena)
                                   │  instantáneo        │──► Botón físico
                                   │                     │
                                   │ Core 0: red         │
                                   │  tarea_eventos      │
                                   │  tarea_comandos     │
                                   └──────────┬──────────┘
                                              │ HTTPS / WSS
                                              ▼
                              ┌───────────────────────────────┐
                              │  Firebase Realtime Database   │
                              │  /alarma-casa-01/telemetry    │  ← log de eventos (POST)
                              │  /alarma-casa-01/commands     │  ← comandos (read/delete)
                              │  /alarma-casa-01/estado       │  ← estado compartido (fuente de verdad)
                              └───────────────┬───────────────┘
                                              │ SDK en tiempo real
                                              ▼
                                   ┌─────────────────────┐
                                   │   App Android       │
                                   │  MainActivity       │
                                   │  HistoryActivity    │
                                   └─────────────────────┘
```

### Puntos de fallo identificados

| # | Punto de fallo | Efecto si no se mitiga |
|---|---|---|
| F1 | Wi-Fi del ESP32 cae | No llegan eventos a la app; el usuario cree que todo está bien |
| F2 | Firebase no responde / timeout | Eventos perdidos, comandos no aplicados |
| F3 | Token de Firebase vence (401) | Bloqueo silencioso de todas las peticiones |
| F4 | ESP32 se cuelga o se reinicia | App muestra el último estado sano como si fuera actual |
| F5 | App sin red (móvil sin datos) | Pantalla vacía / spinner infinito |
| F6 | Comando `commands` se pierde | El usuario pulsa "apagar" y la sirena sigue sonando |
| F7 | Latencia alta de la red | Eventos se encolan y llegan tarde |

## 3. Matriz de contingencia

Cada fila es un escenario de fallo con la respuesta **ya implementada en el código**.

| Fallo | Detección | Respuesta automática | Recuperación | Dónde está implementado |
|---|---|---|---|---|
| **F1** Wi-Fi caído | `WiFi.status() != WL_CONNECTED` antes de cada petición | Las tareas de red salen sin bloquear; el Core 1 sigue evaluando PIR y disparando sirena | `WiFi` reconecta; la próxima petición sale sola | `enviar_evento_red()`, `publicar_estado()`, `consultar_comandos()` |
| **F2** Firebase no responde | `httpCode < 0` (timeout `HTTP_TIMEOUT_MS = 4000`) | 2 intentos por envío, sin cerrar el socket TLS (evita handshake de 6-8 s) | Reintento automático; la conexión TLS se reutiliza | `enviar_evento_red()` |
| **F3** Token vencido | `httpCode == 401` | `token_valido = false` → fuerza re-login en la siguiente pasada | `asegurar_token()` renueva el token; con `USAR_SECRET=1` no aplica | `asegurar_token()`, `autenticar()` |
| **F4** ESP32 caído | **Watchdog de telemetría**: sin datos > 90 s | App muestra `ESP32: Sin datos`, chip gris, tarjetas en modo degradado y "última actualización hace X min" | Al volver la telemetría, `marcarConexionRecibida()` restaura la vista normal | `MainActivity.vigilarConexion()` |
| **F5** App sin red | `OnCancelled` de Firebase / fallo de lectura inicial | Se pinta desde `EstadoCache` (SharedPreferences) el último estado e historial conocidos | El listener de Firebase se restablece al recuperar red | `Conexion.kt` (`EstadoCache`), `MainActivity.aplicarSnapshotEstado()` |
| **F6** Comando perdido | El ESP32 relee `estado/sirena` escrito por la app | **Canal redundante**: aunque `commands` se pierda, `consultar_estado_app()` aplica el cambio de sirena | El ESP32 republica `estado` con `origen="esp32"` como confirmación | `MainActivity.escribirEstadoSirena()`, `consultar_estado_app()` |
| **F7** Latencia alta | `millis()` al encolar vs. al enviar | **Cola FreeRTOS** (`colaEventos`, 10 slots) + hasta 5 re-encolados con `xQueueSendToFront` | Evento no se pierde; se envía cuando la red se libera | `tarea_eventos()`, `publicar_evento()` |
| **F8** App escribe y el ESP32 no confirma | Timeout `CONFIRMATION_TIMEOUT_MS = 5000` | El switch **revierte** al estado confirmado y avisa con un Toast | El usuario puede reintentar; no queda estado mentiroso en pantalla | `MainActivity.timeoutConfirmacion` |
| **F9** Nodo `/estado` borrado | `snapshot.exists() == false` | UI pasa a `Estado desconocido` (nunca inventa un valor) | El ESP32 republica `/estado` en el próximo heartbeat | `mostrarEstadoDesconocido()`, `tarea_comandos()` |

## 4. Controles de diseño (por qué el sistema aguanta)

### 4.1 Desacoplamiento hardware ↔ red
El ESP32 corre **dos tareas en el Core 0** (`tarea_eventos` prioridad 2, `tarea_comandos` prioridad 1) y el **Core 1** ejecuta el `loop()` de hardware.

> Si una petición HTTPS tarda 8 s, la sirena **no espera**: el Core 1 ya la disparó y sigue sonando. La red solo decide *cuándo se enteran los demás*.

### 4.2 Cola persistente de eventos
Los eventos no se envían desde el detector: se **encolan** (`publicar_evento`) y la tarea de red los consume. Si el envío falla, el evento se reinserta al frente de la cola (`xQueueSendToFront`) hasta 5 veces.

### 4.3 Redundancia de canales de control
Para apagar la sirena desde la app hay **dos caminos independientes**:
1. `commands = "apagar"` → lo lee `consultar_comandos()`.
2. `estado/sirena = false, origen = "app"` → lo lee `consultar_estado_app()`.

Si el firmware está ocupado y se pierde el comando, el estado compartido lo recupera en la siguiente pasada (≤ 300 ms).

### 4.4 Fuente única de verdad
El armado **nunca** se deriva de la telemetría. Solo el nodo `/estado` decide el estado. Esto evita el clásico fallo de "se vio un movimiento en un log viejo y la UI cree que la alarma está activa ahora".

### 4.5 Confirmación y reversión (optimistic UI con rollback)
La app escribe de forma optimista, pero si el ESP32 no confirma en 5 s, **revierte** el switch. El usuario nunca ve un estado que no es real.

## 5. Continuidad operativa — qué sigue funcionando en cada escenario

| Escenario | ¿Detecta intrusos? | ¿Suena la sirena? | ¿Silencia el botón físico? | ¿La app notifica? | ¿La app controla? |
|---|---|---|---|---|---|
| Todo operativo | ✅ | ✅ | ✅ | ✅ | ✅ |
| Wi-Fi caído en el ESP32 | ✅ | ✅ | ✅ | ❌ (al recuperar) | ❌ |
| Firebase caído | ✅ | ✅ | ✅ | ❌ | ❌ |
| ESP32 caído | ❌ | ❌ | ❌ | ✅ (avisa "Sin datos") | ❌ |
| App sin red | ✅ | ✅ | ✅ | ⚠️ | ❌ (usa caché) |
| App cerrada | ✅ | ✅ | ✅ | ✅ (vía telemetría) | — |

> **Conclusión de continuidad:** la función de seguridad (detectar + sonar) depende **solo** del ESP32 y sus sensores. Ningún fallo de comunicación puede desactivar la protección.

## 6. Guion de pruebas de caos

Ejecutar en este orden para validar el plan.

| # | Prueba | Cómo | Resultado esperado |
|---|---|---|---|
| T1 | Caída del controlador | Detener la simulación de Wokwi con la app abierta | A los ≤ 90 s: chip `ESP32: Sin datos` en gris + tarjetas degradadas + "última actualización hace X min" |
| T2 | Recuperación | Reiniciar Wokwi | Sin reiniciar la app, el chip vuelve a `Online` y las tarjetas a color normal |
| T3 | Sin red en la app | Activar modo avión | Se mantiene visible el último estado desde caché; banner de "sin conexión" en Historial |
| T4 | Pérdida de comando | Saturar la red del ESP32 (o forzar `PATH_COMMANDS` inválido) y pulsar apagar | La sirena se apaga igualmente por el canal `estado/sirena` |
| T5 | Token vencido | Esperar 55 min o invalidar el token | El firmware detecta 401 y renueva sesión; los eventos siguen saliendo |
| T6 | Evento durante caída de red | Cortar Wi-Fi del ESP32 y provocar movimiento | La sirena suena inmediatamente; el evento se envía al volver la red |
| T7 | Nodo de estado borrado | Borrar `/alarma-casa-01/estado` en la consola Firebase | La app muestra `Estado desconocido`; el ESP32 lo republica en ≤ 30 s |
| T8 | Sin confirmación | Forzar el ESP32 a no republicar estado y mover el switch | A los 5 s el switch revierte y aparece un Toast de aviso |

## 7. Limitaciones conocidas

- **La cola de eventos vive en RAM**: un reinicio del ESP32 pierde los eventos no enviados. Mitigación futura: persistencia en NVS/SPIFFS.
- **El watchdog de la app mide llegada de telemetría**, no un ping activo; con heartbeat de 30 s el umbral de 90 s da 3 periodos de margen.
- **Sin cifrado adicional extremo a extremo** más allá de TLS estándar de Firebase.
- **El `Database Secret` usado en Wokwi** es válido para simulación; en hardware real se usa `USAR_SECRET = 0` con Firebase Auth.

## 8. Trabajo futuro

1. Persistir la cola de eventos en NVS.
2. Notificación push (FCM) que no dependa de que la app esté abierta.
3. Segundo broker/MQTT como canal de respaldo si Firebase cae.
4. Alerta SMS/WhatsApp vía webhook como último recurso.
