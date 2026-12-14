package com.jb.contador

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class Counter(
    val id: String,
    var name: String,
    var value: Long,
    var step: Long = 1,
)

/** Guarda los contadores en el teléfono y avisa a la app y a la burbuja cuando cambian. */
object CounterStore {
    private const val PREFS = "contador"
    private const val KEY_COUNTERS = "counters"
    private const val KEY_ACTIVE = "active"
    private const val KEY_BUBBLE = "bubble_enabled"

    private lateinit var prefs: SharedPreferences
    private val counters = mutableListOf<Counter>()
    private val listeners = mutableSetOf<() -> Unit>()

    var activeId: String? = null
        private set

    fun init(context: Context) {
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        load()
        if (counters.isEmpty()) add("Contador 1")
    }

    fun all(): List<Counter> = counters.toList()

    fun active(): Counter? = counters.firstOrNull { it.id == activeId } ?: counters.firstOrNull()

    var bubbleEnabled: Boolean
        get() = prefs.getBoolean(KEY_BUBBLE, false)
        set(v) {
            prefs.edit().putBoolean(KEY_BUBBLE, v).apply()
        }

    fun addListener(l: () -> Unit) { listeners.add(l) }
    fun removeListener(l: () -> Unit) { listeners.remove(l) }

    fun add(name: String): Counter {
        val c = Counter(UUID.randomUUID().toString(), name, 0)
        counters.add(c)
        if (activeId == null) activeId = c.id
        saveAndNotify()
        return c
    }

    fun change(id: String, delta: Long) {
        val c = counters.firstOrNull { it.id == id } ?: return
        c.value += delta * c.step
        saveAndNotify()
    }

    fun reset(id: String) {
        counters.firstOrNull { it.id == id }?.value = 0
        saveAndNotify()
    }

    fun rename(id: String, name: String) {
        counters.firstOrNull { it.id == id }?.name = name
        saveAndNotify()
    }

    fun setStep(id: String, step: Long) {
        counters.firstOrNull { it.id == id }?.step = if (step < 1) 1 else step
        saveAndNotify()
    }

    fun delete(id: String) {
        counters.removeAll { it.id == id }
        if (activeId == id) activeId = counters.firstOrNull()?.id
        saveAndNotify()
    }

    fun setActive(id: String) {
        activeId = id
        saveAndNotify()
    }

    /** Pasa la burbuja al siguiente contador de la lista. */
    fun nextActive() {
        if (counters.isEmpty()) return
        val idx = counters.indexOfFirst { it.id == activeId }
        activeId = counters[(idx + 1) % counters.size].id
        saveAndNotify()
    }

    private fun load() {
        counters.clear()
        val raw = prefs.getString(KEY_COUNTERS, null)
        if (raw != null) {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                counters.add(
                    Counter(
                        o.getString("id"),
                        o.getString("name"),
                        o.getLong("value"),
                        o.optLong("step", 1),
                    )
                )
            }
        }
        activeId = prefs.getString(KEY_ACTIVE, null)
    }

    private fun saveAndNotify() {
        val arr = JSONArray()
        counters.forEach {
            arr.put(
                JSONObject()
                    .put("id", it.id)
                    .put("name", it.name)
                    .put("value", it.value)
                    .put("step", it.step)
            )
        }
        prefs.edit()
            .putString(KEY_COUNTERS, arr.toString())
            .putString(KEY_ACTIVE, activeId)
            .apply()
        listeners.toList().forEach { it() }
    }
}
