package com.example.cartelemetrydemo

import android.car.Car
import android.car.VehiclePropertyIds
import android.car.hardware.CarPropertyValue
import android.car.hardware.property.CarPropertyManager
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.example.cartelemetrydemo.lua.LuaEngine

class MainActivity : AppCompatActivity() {

    private lateinit var luaEngine: LuaEngine
    private lateinit var carPropertyManager: CarPropertyManager
    private lateinit var car: Car

    private lateinit var speedText: TextView
    private lateinit var fuelText: TextView  // ← NEW
    private lateinit var resultText: TextView

    private val MAX_UPDATE_RATE_HZ = 10f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        luaEngine = LuaEngine()
        luaEngine.loadFromAssets(this, "telemetry_rules.lua")

        speedText = findViewById(R.id.speedText)
        fuelText = findViewById(R.id.fuelText)  // ← NEW
        resultText = findViewById(R.id.resultText)

        // Request both permissions
        val permissions = arrayOf(
            android.car.Car.PERMISSION_SPEED,
            android.car.Car.PERMISSION_ENERGY  // ← NEW for fuel
        )

        if (checkSelfPermission(android.car.Car.PERMISSION_SPEED) != PackageManager.PERMISSION_GRANTED ||
            checkSelfPermission(android.car.Car.PERMISSION_ENERGY) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(permissions, 100)
        } else {
            initCarTelemetry()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 100 && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
            initCarTelemetry()
        } else {
            resultText.text = "Permission denied"
        }
    }

    private fun initCarTelemetry() {
        if (!::car.isInitialized) {
            car = Car.createCar(this)
            carPropertyManager = car.getCarManager(Car.PROPERTY_SERVICE) as CarPropertyManager
        }

        // Register speed callback
        carPropertyManager.registerCallback(
            speedCallback,
            VehiclePropertyIds.PERF_VEHICLE_SPEED,
            MAX_UPDATE_RATE_HZ
        )

        // Register fuel callback ← NEW
        carPropertyManager.registerCallback(
            fuelCallback,
            VehiclePropertyIds.FUEL_LEVEL,
            5f
        )
    }

    private val speedCallback = object : CarPropertyManager.CarPropertyEventCallback {
        override fun onChangeEvent(p: CarPropertyValue<*>?) {
            val speedMps = (p?.value as? Float) ?: 0f
            val speedKmh = speedMps * 3.6f
            val decision = luaEngine.evaluateSpeed(speedKmh.toInt())

            speedText.text = "Speed: %.1f km/h".format(speedKmh)
            resultText.text = "$decision"
        }

        override fun onErrorEvent(propId: Int, areaId: Int) {
            resultText.text = "Error reading speed"
        }
    }

    // Fuel callback
    private val fuelCallback = object : CarPropertyManager.CarPropertyEventCallback {
        override fun onChangeEvent(p: CarPropertyValue<*>?) {
            val fuelPercent = (p?.value as? Float) ?: 0f
            val fuelWarning = luaEngine.evaluateFuel(fuelPercent.toInt())

            fuelText.text = "Fuel: %.1f%%".format(fuelPercent)

            // Combine with speed decision
            val currentDecision = resultText.text.toString()
            if (fuelWarning.isNotEmpty()) {
                resultText.text = "$currentDecision | $fuelWarning"
            }
        }

        override fun onErrorEvent(propId: Int, areaId: Int) {
            fuelText.text = "Error reading fuel"
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::carPropertyManager.isInitialized) {
            carPropertyManager.unregisterCallback(speedCallback)
            carPropertyManager.unregisterCallback(fuelCallback)  // ← NEW
        }
        if (::car.isInitialized && car.isConnected) {
            car.disconnect()
        }
    }
}