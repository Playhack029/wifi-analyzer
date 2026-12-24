package id.wifi.analyzer

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView

class WifiNetworkAdapter : RecyclerView.Adapter<WifiNetworkAdapter.WifiViewHolder>() {

    private var items: List<WifiNetworkItem> = emptyList()

    fun submitList(newItems: List<WifiNetworkItem>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): WifiViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_wifi_network, parent, false)
        return WifiViewHolder(view)
    }

    override fun onBindViewHolder(holder: WifiViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    class WifiViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val tvSsid: TextView = itemView.findViewById(R.id.tvItemSsid)
        private val tvBssid: TextView = itemView.findViewById(R.id.tvItemBssid)
        private val tvRssi: TextView = itemView.findViewById(R.id.tvItemRssi)
        private val pbSignal: ProgressBar = itemView.findViewById(R.id.pbItemSignal)
        private val tvChannel: TextView = itemView.findViewById(R.id.tvItemChannel)
        private val tvFreq: TextView = itemView.findViewById(R.id.tvItemFreq)
        private val tvSecurity: TextView = itemView.findViewById(R.id.tvItemSecurity)

        fun bind(item: WifiNetworkItem) {
            val ctx = itemView.context
            tvSsid.text = item.ssid
            tvBssid.text = item.bssid
            tvRssi.text = "${item.rssiDbm} dBm"

            val sigColor = ContextCompat.getColor(ctx, WifiUtils.rssiColorRes(item.rssiDbm))
            tvRssi.setTextColor(sigColor)
            pbSignal.progress = WifiUtils.rssiToPercent(item.rssiDbm)
            pbSignal.progressTintList = ColorStateList.valueOf(sigColor)

            tvChannel.text = "CH ${item.channel} (${item.channelWidthMhz} MHz)"
            tvFreq.text = "${item.band.label} • ${item.frequencyMhz} MHz"

            val secColor = ContextCompat.getColor(ctx, item.securityLevel.colorRes)
            tvSecurity.text = item.securityLabel
            tvSecurity.setTextColor(secColor)
        }
    }
}
