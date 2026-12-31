package com.veltrix.one

import org.json.JSONArray
import org.json.JSONObject

// type: x = execution, n = number, b = boolean
class Pin(val name: String, val type: Char, val def: Float = 0f)
class Def(val title: String, val ins: List<Pin>, val outs: List<Pin>)
class Node(val id: Int, val type: String, var x: Float, var y: Float, val vals: MutableMap<Int, Float> = mutableMapOf())
data class Link(val from: Int, val out: Int, val to: Int, val inp: Int)

private val X = Pin("", 'x')
private fun num(n: String, d: Float = 0f) = Pin(n, 'n', d)

val DEFS = linkedMapOf(
    "begin" to Def("Begin play", listOf(), listOf(X)),
    "tick" to Def("Tick", listOf(), listOf(X)),
    "left" to Def("Left pressed", listOf(), listOf(X)),
    "right" to Def("Right pressed", listOf(), listOf(X)),
    "up" to Def("Up pressed", listOf(), listOf(X)),
    "down" to Def("Down pressed", listOf(), listOf(X)),
    "branch" to Def("Branch", listOf(X, Pin("If", 'b')), listOf(Pin("True", 'x'), Pin("False", 'x'))),
    "less" to Def("Less than", listOf(num("A"), num("B")), listOf(Pin("A < B", 'b'))),
    "add" to Def("Add", listOf(num("A"), num("B")), listOf(Pin("Sum", 'n'))),
    "dist" to Def("Distance to goal", listOf(), listOf(Pin("Units", 'n'))),
    "move" to Def("Move player", listOf(X, num("X"), num("Y")), listOf(X)),
    "win" to Def("Show Goal!", listOf(X), listOf(X))
)

class Graph {
    val nodes = mutableListOf<Node>()
    val links = mutableListOf<Link>()

    fun node(id: Int) = nodes.first { it.id == id }
    fun add(type: String, x: Float, y: Float) =
        Node((nodes.maxOfOrNull { it.id } ?: 0) + 1, type, x, y).also { nodes.add(it) }
    fun remove(n: Node) { nodes.remove(n); links.removeAll { it.from == n.id || it.to == n.id } }

    private fun reaches(a: Int, b: Int): Boolean = a == b || links.any { it.from == a && reaches(it.to, b) }

    /** Returns an error message, or null when the pins were connected. */
    fun connect(l: Link): String? {
        val t = DEFS.getValue(node(l.from).type).outs[l.out].type
        if (t != DEFS.getValue(node(l.to).type).ins[l.inp].type) return "Those pin types do not match."
        if (t != 'x' && reaches(l.to, l.from)) return "That would create a data loop."
        if (t == 'x') links.removeAll { it.from == l.from && it.out == l.out }
        else links.removeAll { it.to == l.to && it.inp == l.inp }
        links.add(l)
        return null
    }

    fun toJson(): String = JSONObject()
        .put("n", JSONArray(nodes.map { n ->
            val v = JSONObject()
            n.vals.forEach { (k, f) -> v.put(k.toString(), f.toDouble()) }
            JSONArray(listOf(n.id, n.type, n.x.toDouble(), n.y.toDouble(), v))
        }))
        .put("l", JSONArray(links.map { JSONArray(listOf(it.from, it.out, it.to, it.inp)) }))
        .toString()

    fun load(s: String) {
        val o = JSONObject(s)
        nodes.clear(); links.clear()
        val n = o.getJSONArray("n")
        for (i in 0 until n.length()) {
            val a = n.getJSONArray(i)
            val node = Node(a.getInt(0), a.getString(1), a.getDouble(2).toFloat(), a.getDouble(3).toFloat())
            val v = a.getJSONObject(4)
            v.keys().forEach { node.vals[it.toInt()] = v.getDouble(it).toFloat() }
            nodes.add(node)
        }
        val l = o.getJSONArray("l")
        for (i in 0 until l.length()) {
            val a = l.getJSONArray(i)
            links.add(Link(a.getInt(0), a.getInt(1), a.getInt(2), a.getInt(3)))
        }
    }

    fun demo() {
        nodes.clear(); links.clear()
        val r = add("right", 10f, 10f); val m = add("move", 220f, 10f); m.vals[1] = 20f
        val l = add("left", 10f, 140f); val m2 = add("move", 220f, 140f); m2.vals[1] = -20f
        val t = add("tick", 10f, 280f); val d = add("dist", 10f, 370f)
        val c = add("less", 200f, 360f); c.vals[1] = 30f
        val b = add("branch", 390f, 280f); val w = add("win", 580f, 280f)
        links.addAll(listOf(Link(r.id, 0, m.id, 0), Link(l.id, 0, m2.id, 0), Link(t.id, 0, b.id, 0),
            Link(d.id, 0, c.id, 0), Link(c.id, 0, b.id, 1), Link(b.id, 0, w.id, 0)))
    }
}
