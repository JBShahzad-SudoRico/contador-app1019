package com.jb.contador

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.card.MaterialCardView

class CounterAdapter(
    private val onTap: (Counter) -> Unit,
    private val onLongPress: (Counter) -> Unit,
    private val onChange: (Counter, Long) -> Unit,
) : RecyclerView.Adapter<CounterAdapter.VH>() {

    private var items: List<Counter> = emptyList()
    private var activeId: String? = null

    fun submit(list: List<Counter>, active: String?) {
        items = list
        activeId = active
        notifyDataSetChanged()
    }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val card: MaterialCardView = v.findViewById(R.id.card)
        val name: TextView = v.findViewById(R.id.txtName)
        val value: TextView = v.findViewById(R.id.txtValue)
        val active: TextView = v.findViewById(R.id.txtActive)
        val minus: View = v.findViewById(R.id.btnMinus)
        val plus: View = v.findViewById(R.id.btnPlus)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_counter, parent, false))

    override fun getItemCount() = items.size

    override fun onBindViewHolder(h: VH, position: Int) {
        val c = items[position]
        h.name.text = if (c.step == 1L) c.name else "${c.name} (de ${c.step} en ${c.step})"
        h.value.text = c.value.toString()
        val isActive = c.id == activeId
        h.active.visibility = if (isActive) View.VISIBLE else View.INVISIBLE
        h.card.strokeWidth = if (isActive) 4 else 0
        h.card.setOnClickListener { onTap(c) }
        h.card.setOnLongClickListener { onLongPress(c); true }
        h.minus.setOnClickListener { onChange(c, -1) }
        h.plus.setOnClickListener { onChange(c, +1) }
    }
}
