package com.jb.contador

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import com.google.android.material.materialswitch.MaterialSwitch

class MainActivity : AppCompatActivity() {

    private lateinit var adapter: CounterAdapter
    private lateinit var switchBubble: MaterialSwitch
    private val listener: () -> Unit = { refresh() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        adapter = CounterAdapter(
            onTap = { CounterStore.setActive(it.id) },
            onLongPress = { showOptions(it) },
            onChange = { c, d -> CounterStore.change(c.id, d); Haptics.tick(this) },
        )
        findViewById<RecyclerView>(R.id.list).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = this@MainActivity.adapter
        }
        findViewById<ExtendedFloatingActionButton>(R.id.fabAdd).setOnClickListener { askName() }

        switchBubble = findViewById(R.id.switchBubble)
        switchBubble.isChecked = CounterStore.bubbleEnabled
        switchBubble.setOnCheckedChangeListener { _, checked ->
            CounterStore.bubbleEnabled = checked
            if (checked) ensurePermissionsAndStart() else OverlayService.stop(this)
        }

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    override fun onStart() {
        super.onStart()
        CounterStore.addListener(listener)
        refresh()
        // Arrancamos el servicio mientras la app está visible (requisito de Android 12+).
        if (CounterStore.bubbleEnabled) ensurePermissionsAndStart()
    }

    override fun onStop() {
        CounterStore.removeListener(listener)
        super.onStop()
    }

    private fun refresh() {
        adapter.submit(CounterStore.all(), CounterStore.active()?.id)
    }

    private fun ensurePermissionsAndStart() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(
                this,
                "Activa \"Mostrar sobre otras apps\" para Contador y vuelve",
                Toast.LENGTH_LONG,
            ).show()
            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName"),
                )
            )
            return
        }
        OverlayService.start(this)
    }

    private fun askName(existing: Counter? = null) {
        val input = EditText(this).apply {
            setText(existing?.name ?: "Contador ${CounterStore.all().size + 1}")
            selectAll()
        }
        AlertDialog.Builder(this)
            .setTitle(if (existing == null) "Nuevo contador" else "Renombrar")
            .setView(padded(input))
            .setPositiveButton("Guardar") { _, _ ->
                val name = input.text.toString().trim().ifEmpty { "Contador" }
                if (existing == null) CounterStore.add(name) else CounterStore.rename(existing.id, name)
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun askStep(c: Counter) {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(c.step.toString())
            selectAll()
        }
        AlertDialog.Builder(this)
            .setTitle("Sumar/restar de cuánto en cuánto")
            .setView(padded(input))
            .setPositiveButton("Guardar") { _, _ ->
                CounterStore.setStep(c.id, input.text.toString().toLongOrNull() ?: 1)
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun showOptions(c: Counter) {
        val options = arrayOf("Renombrar", "Cambiar incremento", "Reiniciar a 0", "Borrar")
        AlertDialog.Builder(this)
            .setTitle(c.name)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> askName(c)
                    1 -> askStep(c)
                    2 -> confirm("¿Reiniciar \"${c.name}\" a 0?") { CounterStore.reset(c.id) }
                    3 -> confirm("¿Borrar \"${c.name}\"?") { CounterStore.delete(c.id) }
                }
            }
            .show()
    }

    private fun confirm(msg: String, action: () -> Unit) {
        AlertDialog.Builder(this)
            .setMessage(msg)
            .setPositiveButton("Sí") { _, _ -> action() }
            .setNegativeButton("No", null)
            .show()
    }

    private fun padded(v: EditText): LinearLayout {
        val pad = (20 * resources.displayMetrics.density).toInt()
        return LinearLayout(this).apply {
            setPadding(pad, pad / 2, pad, 0)
            addView(v, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        }
    }
}
