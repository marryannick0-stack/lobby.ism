package com.lobbyism.app.data

import android.content.Context
import com.lobbyism.app.core.FieldReport
import org.json.JSONObject

/**
 * Everything the workshop remembers on this phone:
 *  - value overrides (field-tuned config values, merged over config.json at start),
 *  - the running test and its step (survives the restart that applies new values),
 *  - the last result and note of every test.
 *
 * Stays on the phone like all settings (backup rules exclude it).
 */
class WorkshopStore(context: Context) {

    private val prefs = context.getSharedPreferences("lobbyism_workshop", Context.MODE_PRIVATE)

    data class Result(val status: FieldReport.Status, val note: String, val timeMs: Long, val build: String)

    // ------------------------------------------------------------ overrides

    /** Overrides as JSON, applied by [ConfigLoader.load]. Never null; empty = none. */
    fun overrides(): JSONObject = try {
        JSONObject(prefs.getString(KEY_OVERRIDES, "{}") ?: "{}")
    } catch (e: Exception) {
        JSONObject()
    }

    val hasOverrides: Boolean get() = overrides().length() > 0

    /** Sets [values]; a value equal to the shipped default removes the override. */
    fun setOverrides(values: Map<String, Double>, defaults: Map<String, Double>) {
        val o = overrides()
        for ((k, v) in values) {
            val d = defaults[k]
            if (d != null && Math.abs(d - v) < 1e-9) o.remove(k) else o.put(k, if (v == Math.rint(v)) v.toLong() else v)
        }
        prefs.edit().putString(KEY_OVERRIDES, o.toString()).apply()
    }

    fun clearOverrides(keys: Collection<String>? = null) {
        if (keys == null) {
            prefs.edit().remove(KEY_OVERRIDES).apply()
            return
        }
        val o = overrides()
        keys.forEach { o.remove(it) }
        prefs.edit().putString(KEY_OVERRIDES, o.toString()).apply()
    }

    // ---------------------------------------------------------- active test

    var activeTestId: String?
        get() = prefs.getString(KEY_ACTIVE, null)
        set(v) = prefs.edit().apply { if (v == null) remove(KEY_ACTIVE) else putString(KEY_ACTIVE, v) }.apply()

    var activeStep: Int
        get() = prefs.getInt(KEY_STEP, 0)
        set(v) = prefs.edit().putInt(KEY_STEP, v).apply()

    // --------------------------------------------------------------- results

    fun result(testId: String): Result? {
        val raw = prefs.getString(KEY_RESULT + testId, null) ?: return null
        return try {
            val j = JSONObject(raw)
            Result(
                FieldReport.Status.valueOf(j.getString("status")),
                j.optString("note"),
                j.optLong("time"),
                j.optString("build"),
            )
        } catch (e: Exception) {
            null
        }
    }

    fun saveResult(testId: String, r: Result) {
        val j = JSONObject()
            .put("status", r.status.name)
            .put("note", r.note)
            .put("time", r.timeMs)
            .put("build", r.build)
        prefs.edit().putString(KEY_RESULT + testId, j.toString()).apply()
    }

    private companion object {
        const val KEY_OVERRIDES = "overrides"
        const val KEY_ACTIVE = "active_test"
        const val KEY_STEP = "active_step"
        const val KEY_RESULT = "result_"
    }
}
