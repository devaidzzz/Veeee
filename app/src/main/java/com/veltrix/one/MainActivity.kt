package com.veltrix.one

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import java.util.concurrent.CopyOnWriteArrayList

class MainActivity : Activity() {
    private lateinit var game: GameView
    private val graph = Graph()
    private val history = ArrayDeque<String>()
    private val prefs by lazy { getSharedPreferences("veltrix", MODE_PRIVATE) }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val saved = prefs.getString("graph", null)
        if (saved == null || runCatching { graph.load(saved) }.isFailure) graph.demo()

        val boxes = CopyOnWriteArrayList<Box>()
        prefs.getString("scene", "")!!.split(";").forEach { s ->
            val v = s.split(",").mapNotNull { it.toFloatOrNull() }
            if (v.size == 3) boxes.add(Box(v[0], v[1], v[2]))
        }
        game = GameView(this, graph, boxes)
        val flow = FlowView(this, graph) {
            history.addLast(graph.toJson())
            if (history.size > 40) history.removeFirst()
        }
        fun row() = LinearLayout(this)
        fun LinearLayout.button(label: String, action: (Button) -> Unit) {
            val b = Button(this@MainActivity)
            b.text = label
            b.setOnClickListener { action(b) }
            addView(b, LinearLayout.LayoutParams(0, -2, 1f))
        }
        val tools = row()
        tools.button("Play") { game.toggle(); it.text = if (game.playing) "Stop" else "Play" }
        tools.button("Add") {
            val keys = DEFS.keys.toTypedArray()
            AlertDialog.Builder(this).setTitle("Add node")
                .setItems(keys.map { DEFS.getValue(it).title }.toTypedArray()) { _, i -> flow.addNode(keys[i]) }
                .show()
        }
        tools.button("Delete") { flow.deleteSelected() }
        tools.button("Undo") { history.removeLastOrNull()?.let { graph.load(it); flow.clear() } }
        tools.button("Scene") { sceneList(boxes) }
        val arrows = row()
        listOf("◀" to "left", "▲" to "up", "▼" to "down", "▶" to "right")
            .forEach { (label, event) -> arrows.button(label) { game.fire(event) } }

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.fitsSystemWindows = true
        root.addView(tools)
        root.addView(game, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(arrows)
        root.addView(flow, LinearLayout.LayoutParams(-1, 0, 2f))
        setContentView(root)
    }

    private fun sceneList(boxes: CopyOnWriteArrayList<Box>) {
        val names = listOf("+ Add cube") + boxes.mapIndexed { i, b -> "Cube ${i + 1}  (${b.x}, ${b.z})" }
        AlertDialog.Builder(this).setTitle("Scene").setItems(names.toTypedArray()) { _, i ->
            if (i == 0) { boxes.add(Box(0f, -3f, 1f)); inspect(boxes, boxes.lastIndex) }
            else inspect(boxes, i - 1)
            game.requestRender()
        }.show()
    }

    private fun inspect(boxes: CopyOnWriteArrayList<Box>, i: Int) {
        val b = boxes[i]
        val form = LinearLayout(this)
        form.orientation = LinearLayout.VERTICAL
        val fields = listOf("X" to b.x, "Z" to b.z, "Size" to b.size).map { (name, value) ->
            form.addView(TextView(this).apply { text = name })
            EditText(this).apply { setText(value.toString()); form.addView(this) }
        }
        AlertDialog.Builder(this).setTitle("Cube ${i + 1}").setView(form)
            .setPositiveButton("Save") { _, _ ->
                val v = fields.map { it.text.toString().toFloatOrNull() }
                boxes[i] = Box(v[0] ?: b.x, v[1] ?: b.z, v[2] ?: b.size)
                game.requestRender()
            }
            .setNegativeButton("Delete") { _, _ -> boxes.removeAt(i); game.requestRender() }
            .show()
    }

    override fun onResume() {
        super.onResume()
        game.onResume()
    }

    override fun onPause() {
        super.onPause()
        game.onPause()
        val scene = game.boxes.joinToString(";") { "${it.x},${it.z},${it.size}" }
        prefs.edit().putString("scene", scene).apply()
        prefs.edit().putString("graph", graph.toJson()).apply()
    }
}
