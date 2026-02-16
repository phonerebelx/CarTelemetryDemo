package com.example.cartelemetrydemo.lua

import android.content.Context
import android.util.Log
import org.luaj.vm2.Globals
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue
import org.luaj.vm2.lib.jse.JsePlatform

class LuaEngine {

    private val globals: Globals = JsePlatform.standardGlobals()

    fun loadFromAssets(context: Context, fileName: String) {
        val inputStream = context.assets.open(fileName)
        val script = inputStream.bufferedReader().use { it.readText() }
        Log.d(TAG, "Loaded Lua script: $fileName")
        globals.load(script).call()
    }

    /**
     * Main entry point: Pass property data to Lua, get actions back
     */
    fun onPropertyChange(data: PropertyData): List<LuaAction> {
        val function = globals.get("onPropertyChange")

        // Create Lua table with property data
        val dataTable = LuaValue.tableOf()
        dataTable.set("property_id", LuaValue.valueOf(data.propertyId))
        dataTable.set("event_type", LuaValue.valueOf(data.eventType))
        dataTable.set("timestamp_nanos", LuaValue.valueOf(data.timestampNanos.toDouble()))

        data.intValue?.let { dataTable.set("int_value", LuaValue.valueOf(it)) }
        data.floatValue?.let { dataTable.set("float_value", LuaValue.valueOf(it.toDouble())) }
        data.latitude?.let { dataTable.set("latitude", LuaValue.valueOf(it)) }
        data.longitude?.let { dataTable.set("longitude", LuaValue.valueOf(it)) }

        // Call Lua function
        val result = function.call(dataTable)

        // Parse actions from Lua
        return parseActionsFromLua(result)
    }

    /**
     * Called when stop button is clicked
     */
    fun onStopRequested(): List<LuaAction> {
        val function = globals.get("onStopRequested")
        val result = function.call()
        return parseActionsFromLua(result)
    }

    /**
     * Parse Lua table of actions into Kotlin list
     */
    private fun parseActionsFromLua(luaValue: LuaValue): List<LuaAction> {
        val actions = mutableListOf<LuaAction>()

        if (luaValue.istable()) {
            val table = luaValue as LuaTable
            var key = LuaValue.NIL

            while (true) {
                val next = table.next(key)
                if (next.arg1().isnil()) break

                key = next.arg1()
                val actionTable = next.arg(2)

                if (actionTable.istable()) {
                    val actionType = actionTable.get("type").tojstring()
                    val params = mutableMapOf<String, Any>()

                    // Parse params
                    val paramsTable = actionTable.get("params")
                    if (paramsTable.istable()) {
                        var paramKey = LuaValue.NIL
                        while (true) {
                            val paramNext = (paramsTable as LuaTable).next(paramKey)
                            if (paramNext.arg1().isnil()) break

                            paramKey = paramNext.arg1()
                            val paramValue = paramNext.arg(2)

                            when {
                                paramValue.isstring() -> params[paramKey.tojstring()] = paramValue.tojstring()
                                paramValue.isnumber() -> params[paramKey.tojstring()] = paramValue.todouble()
                                paramValue.isboolean() -> params[paramKey.tojstring()] = paramValue.toboolean()
                            }
                        }
                    }

                    actions.add(LuaAction(actionType, params))
                }
            }
        }

        return actions
    }

    companion object {
        private const val TAG = "LuaEngine"
    }
}