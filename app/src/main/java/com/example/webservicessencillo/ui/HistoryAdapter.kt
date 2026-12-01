package com.example.webservicessencillo.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.webservicessencillo.R
import com.example.webservicessencillo.model.EventUiModel

/** Adapter de la lista de eventos del Historial. */
class HistoryAdapter : ListAdapter<EventUiModel, HistoryAdapter.EventViewHolder>(DIFF) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): EventViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_event, parent, false)
        return EventViewHolder(view)
    }

    override fun onBindViewHolder(holder: EventViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    class EventViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {

        private val iconContainer: View = itemView.findViewById(R.id.iconContainer)
        private val iconEvent: ImageView = itemView.findViewById(R.id.iconEvent)
        private val txtTitle: TextView = itemView.findViewById(R.id.txtEventTitle)
        private val txtDate: TextView = itemView.findViewById(R.id.txtEventDate)
        private val txtDetail: TextView = itemView.findViewById(R.id.txtEventDetail)

        fun bind(event: EventUiModel) {
            val context = itemView.context

            txtTitle.text = event.title
            txtDate.text = event.dateLabel
            txtDetail.text = event.detail

            // El diseño usa rojo para alertas y verde para registros de sistema.
            val accent = if (event.isAlert) R.color.sh_danger else R.color.sh_positive_bright
            iconEvent.setColorFilter(ContextCompat.getColor(context, accent))
            iconEvent.setImageResource(
                if (event.isAlert) R.drawable.ic_warning else R.drawable.ic_shield_home,
            )
            txtTitle.setTextColor(ContextCompat.getColor(context, R.color.sh_text_primary))

            iconContainer.setBackgroundResource(
                if (event.isAlert) R.drawable.bg_card_sensor_alert else R.drawable.bg_icon_container,
            )
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<EventUiModel>() {
            override fun areItemsTheSame(oldItem: EventUiModel, newItem: EventUiModel): Boolean =
                oldItem.timestampMillis == newItem.timestampMillis && oldItem.title == newItem.title

            override fun areContentsTheSame(oldItem: EventUiModel, newItem: EventUiModel): Boolean =
                oldItem == newItem
        }
    }
}
