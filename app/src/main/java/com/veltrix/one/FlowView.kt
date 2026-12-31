package com.veltrix.one

import android.app.AlertDialog
import android.content.Context
import android.graphics.*
import android.text.InputType
import android.view.*
import android.widget.EditText
import android.widget.Toast
import kotlin.math.hypot

private class Hit(val node: Node, val out: Boolean, val index: Int)

class FlowView(context: Context, private val g: Graph, private val changing: () -> Unit) : View(context) {
    private val d = resources.displayMetrics.density
    private var zoom = 0.75f
    private var ox = 0f
    private var oy = 0f
    var selected: Node? = null
        private set
    private var pending: Hit? = null
    private var dragged: Node? = null
    private var lastX = 0f
    private var lastY = 0f
    private var travel = 0f
    private var recorded = false
    private var multi = false
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val scaler = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(s: ScaleGestureDetector): Boolean {
            val z = (zoom * s.scaleFactor).coerceIn(0.3f, 1.8f)
            val k = z / zoom
            ox = s.focusX - (s.focusX - ox) * k
            oy = s.focusY - (s.focusY - oy) * k
            zoom = z; invalidate()
            return true
        }
    })

    private fun def(n: Node) = DEFS.getValue(n.type)
    private fun height(n: Node) = 30f + 30f * (def(n).ins.size + def(n).outs.size)
    private fun pinX(n: Node, out: Boolean) = n.x + if (out) 170f else 0f
    private fun pinY(n: Node, out: Boolean, i: Int) = n.y + 45f + 30f * (i + if (out) def(n).ins.size else 0)
    private fun color(t: Char) = when (t) { 'x' -> Color.WHITE; 'b' -> Color.rgb(139, 92, 255); else -> Color.rgb(46, 230, 224) }

    private fun pinAt(x: Float, y: Float): Hit? {
        for (n in g.nodes.asReversed()) for (out in listOf(false, true)) {
            val pins = if (out) def(n).outs else def(n).ins
            for (i in pins.indices)
                if (hypot(x - pinX(n, out), y - pinY(n, out, i)) < 16f) return Hit(n, out, i)
        }
        return null
    }

    private fun toast(s: String) = Toast.makeText(context, s, Toast.LENGTH_SHORT).show()

    private fun join(a: Hit, b: Hit) {
        if (a.out == b.out) { toast("Connect an output to an input."); return }
        val o = if (a.out) a else b
        val i = if (a.out) b else a
        changing()
        g.connect(Link(o.node.id, o.index, i.node.id, i.index))?.let { toast(it) }
    }

    private fun tapPin(h: Hit) {
        val a = pending
        if (a == null) { pending = h; toast("Now tap the other pin."); return }
        pending = null
        if (a.node == h.node && a.out == h.out && a.index == h.index) {
            changing()
            g.links.removeAll {
                if (h.out) it.from == h.node.id && it.out == h.index
                else it.to == h.node.id && it.inp == h.index
            }
        } else join(a, h)
    }

    private fun edit(n: Node, i: Int) {
        val box = EditText(context)
        box.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED or InputType.TYPE_NUMBER_FLAG_DECIMAL
        box.setText((n.vals[i] ?: def(n).ins[i].def).toString())
        AlertDialog.Builder(context).setTitle(def(n).ins[i].name).setView(box)
            .setPositiveButton("Save") { _, _ ->
                box.text.toString().toFloatOrNull()?.let { changing(); n.vals[i] = it; invalidate() }
            }.show()
    }

    fun deleteSelected() {
        val n = selected ?: run { toast("Tap a node first."); return }
        changing(); g.remove(n); clear()
    }

    fun clear() { selected = null; pending = null; dragged = null; invalidate() }

    fun addNode(type: String) { changing(); selected = g.add(type, (30f * d - ox) / (d * zoom), (30f * d - oy) / (d * zoom)); invalidate() }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        scaler.onTouchEvent(e)
        val s = d * zoom
        val x = (e.x - ox) / s
        val y = (e.y - oy) / s
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = e.x; lastY = e.y; travel = 0f; recorded = false; multi = false
                dragged = if (pinAt(x, y) == null)
                    g.nodes.lastOrNull { x >= it.x && x <= it.x + 170 && y >= it.y && y <= it.y + height(it) } else null
                selected = dragged ?: selected.takeIf { pinAt(x, y) != null }
            }
            MotionEvent.ACTION_POINTER_DOWN -> { multi = true; dragged = null }
            MotionEvent.ACTION_MOVE -> if (!multi) {
                val dx = e.x - lastX
                val dy = e.y - lastY
                travel += hypot(dx, dy)
                lastX = e.x; lastY = e.y
                val n = dragged
                if (n != null) {
                    if (travel > 8 * d) {
                        if (!recorded) { changing(); recorded = true }
                        n.x += dx / s; n.y += dy / s
                    }
                } else if (travel > 8 * d) { ox += dx; oy += dy }
            }
            MotionEvent.ACTION_UP -> if (!multi) {
                val pin = pinAt(x, y)
                if (travel <= 8 * d) {
                    val n = dragged
                    if (pin != null) tapPin(pin)
                    else if (n != null) {
                        val i = ((y - n.y - 30) / 30).toInt()
                        if (y >= n.y + 30 && i < def(n).ins.size && def(n).ins[i].type == 'n' &&
                            g.links.none { it.to == n.id && it.inp == i }) edit(n, i)
                    } else pending = null
                }
                dragged = null
            }
        }
        invalidate()
        return true
    }

    override fun onDraw(c: Canvas) {
        c.drawColor(Color.rgb(14, 12, 20))
        c.save(); c.translate(ox, oy); c.scale(d * zoom, d * zoom)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = 3f
        for (l in g.links) {
            val a = g.node(l.from)
            val b = g.node(l.to)
            val x1 = pinX(a, true); val y1 = pinY(a, true, l.out)
            val x2 = pinX(b, false); val y2 = pinY(b, false, l.inp)
            paint.color = color(def(a).outs[l.out].type)
            c.drawPath(Path().apply { moveTo(x1, y1); cubicTo(x1 + 60, y1, x2 - 60, y2, x2, y2) }, paint)
        }
        paint.style = Paint.Style.FILL; paint.textSize = 13f
        for (n in g.nodes) {
            paint.color = if (n == selected) Color.rgb(46, 230, 224) else Color.rgb(46, 42, 61)
            c.drawRoundRect(n.x - 2, n.y - 2, n.x + 172, n.y + height(n) + 2, 9f, 9f, paint)
            paint.color = Color.rgb(23, 21, 31)
            c.drawRoundRect(n.x, n.y, n.x + 170, n.y + height(n), 8f, 8f, paint)
            paint.color = Color.rgb(59, 37, 128)
            c.drawRect(n.x, n.y + 2, n.x + 170, n.y + 30, paint)
            paint.color = Color.WHITE
            c.drawText(def(n).title, n.x + 10, n.y + 21, paint)
            for (out in listOf(false, true)) (if (out) def(n).outs else def(n).ins).forEachIndexed { i, p ->
                val y = pinY(n, out, i)
                var label = p.name
                if (!out && p.type == 'n' && g.links.none { it.to == n.id && it.inp == i })
                    label += "  [${n.vals[i] ?: p.def}]"
                paint.color = Color.WHITE
                c.drawText(label, if (out) n.x + 158 - paint.measureText(label) else n.x + 12, y + 5, paint)
                paint.color = color(p.type)
                val armed = pending?.let { it.node == n && it.out == out && it.index == i } == true
                c.drawCircle(pinX(n, out), y, if (armed) 10f else 6f, paint)
            }
        }
        c.restore()
    }
}
