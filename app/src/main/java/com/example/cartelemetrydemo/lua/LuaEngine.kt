package com.example.cartelemetrydemo.lua

import android.content.Context
import org.luaj.vm2.Globals
import org.luaj.vm2.LuaValue
import org.luaj.vm2.lib.jse.JsePlatform

class LuaEngine {

    private val globals: Globals = JsePlatform.standardGlobals()

    fun loadScript(script: String) {
        globals.load(script).call()
    }

    fun loadFromAssets(context: Context, fileName: String) {
        val inputStream = context.assets.open(fileName)
        val script = inputStream.bufferedReader().use { it.readText() }
        globals.load(script).call()
    }

    fun evaluateSpeed(speed: Int): String {
        val function = globals.get("evaluateSpeed")
        val result = function.call(LuaValue.valueOf(speed))
        return result.tojstring()
    }

    // ← NEW: Evaluate fuel level
    fun evaluateFuel(fuelPercent: Int): String {
        val function = globals.get("evaluateFuel")
        val result = function.call(LuaValue.valueOf(fuelPercent))
        return result.tojstring()
    }
}