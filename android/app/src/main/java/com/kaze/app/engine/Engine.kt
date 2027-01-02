package com.kaze.app.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal object Native {
    init {
        System.loadLibrary("bloodytube")
        System.loadLibrary("bridge")
    }

    external fun ask(question: ByteArray): ByteArray?
}

class Trouble(message: String) : Exception(message)

/** Part of what is shown without a connection. */
const val OFFLINE = "No internet connection"

/** The engine words its troubles for the computer app, where play is what tries again. */
private fun String.forPhone() = removeSuffix(". Press play to retry").replace("No connection to YouTube Music", OFFLINE)

/** The Blood engine shared with the Mac app. Every call blocks, so use [ask] from coroutines and [askNow] only on worker threads. */
object Engine {
    private val lanes = Dispatchers.IO.limitedParallelism(6)

    fun askNow(op: String, with: Map<String, Any> = emptyMap()): Any {
        val question = JSONObject(with).put("op", op).toString()
        val raw = Native.ask(question.toByteArray()) ?: throw Trouble("The engine gave no answer")
        val answer = JSONObject(String(raw))
        if (!answer.has("data")) throw Trouble(answer.optString("trouble", "Something went wrong").forPhone())
        return answer.get("data")
    }

    suspend fun ask(op: String, with: Map<String, Any> = emptyMap()): Any = withContext(lanes) { askNow(op, with) }
}
