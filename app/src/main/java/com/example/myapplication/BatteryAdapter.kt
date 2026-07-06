package com.example.myapplication

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class BatteryAdapter : RecyclerView.Adapter<BatteryAdapter.ViewHolder>() {

    private var records: List<BatteryRecord> = emptyList()

    fun submitList(newList: List<BatteryRecord>) {
        records = newList
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_battery_record, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val record = records[position]

        // Định dạng ngày tháng hiển thị
        val sdf = SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault())
        holder.tvTime.text = sdf.format(Date(record.timestamp))

        holder.tvCapacity.text = String.format(Locale.US, "%.0f mAh", record.actualCapacityMah)
        holder.tvSoh.text = String.format(Locale.US, "SoH: %.1f%%", record.sohPercent)
    }

    override fun getItemCount(): Int = records.size

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvTime: TextView = view.findViewById(R.id.tvItemTime)
        val tvCapacity: TextView = view.findViewById(R.id.tvItemCapacity)
        val tvSoh: TextView = view.findViewById(R.id.tvItemSoh)
    }
}