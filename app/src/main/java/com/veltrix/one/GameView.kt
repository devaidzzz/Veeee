package com.veltrix.one

import android.content.Context
import android.opengl.GLES20.*
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.view.MotionEvent
import android.widget.Toast
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CopyOnWriteArrayList
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.*

data class Box(val x: Float, val z: Float, val size: Float)

class GameView(context: Context, private val g: Graph, val boxes: CopyOnWriteArrayList<Box>) :
    GLSurfaceView(context), GLSurfaceView.Renderer {
    @Volatile private var px = 60f
    @Volatile private var py = 80f
    @Volatile private var yaw = 0.3f
    private var lastX = 0f
    private var won = false
    var playing = false
        private set
    private var steps = 0
    private val tick = object : Runnable {
        override fun run() {
            fire("tick")
            if (playing) postDelayed(this, 100)
        }
    }
    private var program = 0
    private var aspect = 1f
    private val cube = run {
        // 6 faces, 2 triangles each: x, y, z, brightness
        val data = mutableListOf<Float>()
        for (axis in 0..2) for (side in listOf(-0.5f, 0.5f)) {
            val shade = if (axis == 1) (if (side > 0) 1f else 0.3f) else if (axis == 0) 0.55f else 0.75f
            for ((u, v) in listOf(-0.5f to -0.5f, 0.5f to -0.5f, 0.5f to 0.5f, -0.5f to -0.5f, 0.5f to 0.5f, -0.5f to 0.5f)) {
                val p = mutableListOf(u, v)
                p.add(axis, side)
                data.addAll(p); data.add(shade)
            }
        }
        ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
            .apply { put(data.toFloatArray()); position(0) }
    }

    init {
        setEGLContextClientVersion(2)
        setRenderer(this)
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    fun toggle() {
        playing = !playing
        removeCallbacks(tick)
        px = 60f; py = 80f
        won = false
        if (playing) { fire("begin"); post(tick) }
        requestRender()
    }

    fun fire(event: String) {
        if (!playing) return
        g.nodes.filter { it.type == event }.forEach { steps = 0; exec(it.id, 0) }
        requestRender()
    }

    private fun value(n: Node, i: Int, depth: Int = 0): Float {
        val link = g.links.find { it.to == n.id && it.inp == i }
            ?: return n.vals[i] ?: DEFS.getValue(n.type).ins[i].def
        if (depth > 50) return 0f
        val s = g.node(link.from)
        fun v(j: Int) = value(s, j, depth + 1)
        return when (s.type) {
            "less" -> if (v(0) < v(1)) 1f else 0f
            "add" -> v(0) + v(1)
            "dist" -> hypot(px - 220f, py - 80f)
            else -> 0f
        }
    }

    private fun exec(id: Int, out: Int) {
        val link = g.links.find { it.from == id && it.out == out } ?: return
        if (++steps > 200) return
        val n = g.node(link.to)
        when (n.type) {
            "branch" -> { exec(n.id, if (value(n, 1) != 0f) 0 else 1); return }
            "move" -> { px += value(n, 1); py -= value(n, 2) }
            "win" -> if (!won) { won = true; Toast.makeText(context, "Goal!", Toast.LENGTH_SHORT).show() }
        }
        exec(n.id, 0)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.action == MotionEvent.ACTION_MOVE) { yaw += (e.x - lastX) / 200f; requestRender() }
        lastX = e.x
        return true
    }

    private fun shader(type: Int, src: String) = glCreateShader(type).also { glShaderSource(it, src); glCompileShader(it) }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        program = glCreateProgram()
        glAttachShader(program, shader(GL_VERTEX_SHADER,
            "uniform mat4 m; attribute vec3 p; attribute float s; varying float l; void main(){ l=s; gl_Position=m*vec4(p,1.0); }"))
        glAttachShader(program, shader(GL_FRAGMENT_SHADER,
            "precision mediump float; uniform vec3 c; varying float l; void main(){ gl_FragColor=vec4(c*l,1.0); }"))
        glLinkProgram(program)
        glEnable(GL_DEPTH_TEST)
        glClearColor(0.035f, 0.027f, 0.06f, 1f)
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        glViewport(0, 0, w, h)
        aspect = w.toFloat() / h
    }

    override fun onDrawFrame(gl: GL10?) {
        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
        glUseProgram(program)
        val vp = FloatArray(16)
        val view = FloatArray(16)
        val proj = FloatArray(16)
        Matrix.perspectiveM(proj, 0, 50f, aspect, 0.1f, 100f)
        Matrix.setLookAtM(view, 0, 14f * sin(yaw), 9f, 14f * cos(yaw), 0f, 0f, 0f, 0f, 1f, 0f)
        Matrix.multiplyMM(vp, 0, proj, 0, view, 0)
        val p = glGetAttribLocation(program, "p")
        val s = glGetAttribLocation(program, "s")
        cube.position(0); glVertexAttribPointer(p, 3, GL_FLOAT, false, 16, cube); glEnableVertexAttribArray(p)
        cube.position(3); glVertexAttribPointer(s, 1, GL_FLOAT, false, 16, cube); glEnableVertexAttribArray(s)
        fun draw(x: Float, y: Float, z: Float, w: Float, h: Float, r: Float, gr: Float, b: Float) {
            val model = FloatArray(16)
            val mvp = FloatArray(16)
            Matrix.setIdentityM(model, 0)
            Matrix.translateM(model, 0, x, y, z)
            Matrix.scaleM(model, 0, w, h, w)
            Matrix.multiplyMM(mvp, 0, vp, 0, model, 0)
            glUniformMatrix4fv(glGetUniformLocation(program, "m"), 1, false, mvp, 0)
            glUniform3f(glGetUniformLocation(program, "c"), r, gr, b)
            glDrawArrays(GL_TRIANGLES, 0, 36)
        }
        draw(0f, -0.1f, 0f, 14f, 0.2f, 0.18f, 0.16f, 0.25f)
        draw(0f, 0.05f, 0f, 1.2f, 0.1f, 0.18f, 0.9f, 0.88f)
        draw((px - 220f) / 30f, 0.5f, (py - 80f) / 30f, 0.8f, 0.8f, 0.55f, 0.36f, 1f)
        for (b in boxes) draw(b.x, b.size / 2, b.z, b.size, b.size, 0.55f, 0.55f, 0.65f)
    }
}
