# SafeHome IoT 🛡️

Sistema de alarma anti-intrusión con **ESP32 + Firebase Realtime Database + App Android (Kotlin, Material 3)**.

El ESP32 vigila dos sensores PIR y acciona una sirena; la app Android muestra el estado, el histórico de eventos y permite armar/desarmar y silenciar de forma remota.

---

## 🎯 Características

- **Detección en tiempo real** con dos sensores PIR y sirena PWM no bloqueante (melodía suave).
- **Multitarea FreeRTOS**: Core 1 atiende hardware, Core 0 atiende red → la sirena nunca espera a la nube.
- **Estado compartido** (`/estado`) como fuente única de verdad entre el pulsador físico y el switch de la app.
- **Concurrencia Thread-Safe mediante Semáforos**: Uso de mutex (FreeRTOS) para evitar que las tareas de envío de eventos y de escucha de comandos corrompan la sesión TLS compartida.
- **Cola de eventos** con reintentos para no perder avisos.
- **Autenticación** con Firebase Auth (correo y contraseña); el dispositivo puede usar Auth o Database Secret.
- **App Android** con login, dashboard, historial filtrable y ajustes.
- **Plan de contingencia** completo → ver [`docs/CONTINGENCIA.md`](docs/CONTINGENCIA.md).

## 🏗️ Arquitectura

```text
ESP32 (Core 1)  Sensores + Sirena + Botón
ESP32 (Core 0)  tarea_eventos  → POST  /alarma-casa-01/telemetry
                tarea_comandos → GET   /alarma-casa-01/commands
                               → GET/PUT /alarma-casa-01/estado
App Android     Escucha /telemetry y /estado; escribe /commands y /estado
```

## 🗂️ Estructura del repositorio

```text
.
├── app/                     # App Android (Kotlin, View Binding)
│   └── src/main/java/.../   # MainActivity, HistoryActivity, SettingsActivity, LoginActivity
├── wokwi/                   # Firmware ESP32 para el simulador Wokwi
│   ├── sketch_min.ino       # Firmware principal (v4)
│   └── arduino_secrets.example.h
├── docs/
│   └── CONTINGENCIA.md      # Plan de contingencia y continuidad operativa
├── php/                     # Backend auxiliar (prácticas MySQL)
└── README.md
```

## 🚀 Puesta en marcha

### 1. Firmware (Wokwi)

1. Copia `wokwi/arduino_secrets.example.h` a `wokwi/arduino_secrets.h`.
2. Rellena tus credenciales (`FIREBASE_HOST`, `API_KEY`, usuario y contraseña, etc.).
3. Abre `wokwi/sketch_min.ino` en el editor de Wokwi y añade las librerías `ArduinoJson`, `WiFi`, `HTTPClient`.
4. Ejecuta la simulación y revisa el **monitor serie** para verificar la conexión y el *heartbeat*.

> ⚠️ `arduino_secrets.h` está en `.gitignore` y **no** debe publicarse.

### 2. App Android

1. Descarga tu `google-services.json` desde Firebase Console y colócalo en `app/`.
2. Abre el proyecto en **Android Studio**.
3. Configura el SDK en `local.properties`.
4. Compila y ejecuta en un dispositivo o emulador:

```bash
./gradlew app:assembleDebug
```

## 🔐 Seguridad

- **Nunca** subas `wokwi/arduino_secrets.h`, `local.properties` ni `app/google-services.json` a un repositorio público.
- Las credenciales del ESP32 se gestionan con `USAR_SECRET` (simulación) / Firebase Auth (producción).
- Las reglas de Firebase Database deben restringir la escritura al usuario autenticado y al UID del dispositivo.

## 🧪 Pruebas

Las pruebas de caos y validación de contingencia están en [`docs/CONTINGENCIA.md`](docs/CONTINGENCIA.md#6-guion-de-pruebas-de-caos).

## 📄 Licencia

Uso educativo — proyecto académico de IoT.
