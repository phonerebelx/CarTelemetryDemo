package com.example.cartelemetrydemo

import android.Manifest
import android.car.Car
import android.car.VehiclePropertyIds
import android.car.hardware.CarPropertyValue
import android.car.hardware.property.CarPropertyManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import com.example.cartelemetrydemo.lua.LuaEngine
import com.example.cartelemetrydemo.lua.PropertyData
import com.example.cartelemetrydemo.lua.LuaAction

/**
 * Lua-Centric Car Telemetry Demo
 * Kotlin ONLY passes data to Lua and executes Lua's commands
 * ALL logic lives in Lua (like real AAOS)
 */
class MainActivity : AppCompatActivity() {

    private lateinit var luaEngine: LuaEngine
    private lateinit var carPropertyManager: CarPropertyManager
    private lateinit var car: Car
    private lateinit var locationManager: LocationManager
    private lateinit var connectivityManager: ConnectivityManager

    // UI Elements
    private lateinit var speedText: TextView
    private lateinit var gearText: TextView
    private lateinit var fuelText: TextView
    private lateinit var ignitionText: TextView
    private lateinit var networkText: TextView
    private lateinit var locationText: TextView
    private lateinit var statusText: TextView
    private lateinit var resultText: TextView
    private lateinit var btnStopAll: Button

    // Handler for delayed actions (Lua may request delays)
    private val handler = Handler(Looper.getMainLooper())

    // Data buffers (managed by Lua state)
    private val speedDataBuffer = mutableListOf<SpeedData>()

    data class SpeedData(val timestamp: Long, val speed: Float)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // Initialize Lua engine
        luaEngine = LuaEngine()
        luaEngine.loadFromAssets(this, "telemetry_script.lua")

        initializeUI()

        val permissions = arrayOf(
            Car.PERMISSION_SPEED,
            Car.PERMISSION_POWERTRAIN,
            Car.PERMISSION_ENERGY,
            Car.PERMISSION_CAR_INFO,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_NETWORK_STATE
        )

        if (permissions.any { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }) {
            requestPermissions(permissions, 100)
        } else {
            initCarTelemetry()
            initLocationTracking()
            initNetworkMonitoring()
        }
    }

    private fun initializeUI() {
        speedText = findViewById(R.id.speedText)
        gearText = findViewById(R.id.gearText)
        fuelText = findViewById(R.id.fuelText)
        ignitionText = findViewById(R.id.ignitionText)
        networkText = findViewById(R.id.networkText)
        locationText = findViewById(R.id.locationText)
        statusText = findViewById(R.id.statusText)
        resultText = findViewById(R.id.resultText)
        btnStopAll = findViewById(R.id.btnStopAll)

        btnStopAll.setOnClickListener {
            // Ask Lua what to do when stop button is clicked
            val actions = luaEngine.onStopRequested()
            executeActions(actions)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 100 && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
            initCarTelemetry()
            initLocationTracking()
            initNetworkMonitoring()
        }
    }

    private fun initCarTelemetry() {
        if (!::car.isInitialized) {
            car = Car.createCar(this)
            carPropertyManager = car.getCarManager(Car.PROPERTY_SERVICE) as CarPropertyManager
        }

        // Register for IGNITION_STATE
        try {
            carPropertyManager.registerCallback(
                ignitionCallback,
                VehiclePropertyIds.IGNITION_STATE,
                CarPropertyManager.SENSOR_RATE_ONCHANGE
            )
            Log.i(TAG, "✓ Registered ignition callback")
        } catch (e: Exception) {
            Log.w(TAG, "✗ Could not register ignition: ${e.message}")
        }

        // Register for SPEED
        try {
            carPropertyManager.registerCallback(
                speedCallback,
                VehiclePropertyIds.PERF_VEHICLE_SPEED,
                1f
            )
            Log.i(TAG, "✓ Registered speed callback")
        } catch (e: Exception) {
            Log.e(TAG, "❌ Speed registration failed: ${e.message}")
        }

        // Register for GEAR
        try {
            carPropertyManager.registerCallback(
                gearCallback,
                VehiclePropertyIds.GEAR_SELECTION,
                CarPropertyManager.SENSOR_RATE_ONCHANGE
            )
            Log.i(TAG, "✓ Registered gear callback")
        } catch (e: Exception) {
            Log.w(TAG, "⚠ Gear not available: ${e.message}")
        }

        // Register for FUEL
        try {
            carPropertyManager.registerCallback(
                fuelCallback,
                VehiclePropertyIds.FUEL_LEVEL,
                1f
            )
            Log.i(TAG, "✓ Registered fuel callback")
        } catch (e: Exception) {
            Log.w(TAG, "⚠ Fuel not available: ${e.message}")
        }
    }

    private fun initLocationTracking() {
        if (ActivityCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager

        try {
            locationManager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER,
                1000L,
                10f,
                locationListener
            )
            Log.i(TAG, "✓ Location tracking started")
        } catch (e: Exception) {
            Log.e(TAG, "❌ Location tracking failed: ${e.message}")
        }
    }

    private fun initNetworkMonitoring() {
        connectivityManager = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

        val networkRequest = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()

        val networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                super.onAvailable(network)

                // Just pass data to Lua, let Lua decide what to do
                val data = PropertyData(
                    propertyId = 0,  // Not a VHAL property
                    eventType = "network_available",
                    timestampNanos = SystemClock.elapsedRealtimeNanos()
                )

                val actions = luaEngine.onPropertyChange(data)

                runOnUiThread {
                    networkText.text = "Network: CONNECTED"
                    executeActions(actions)
                }
            }

            override fun onLost(network: Network) {
                super.onLost(network)

                val data = PropertyData(
                    propertyId = 0,
                    eventType = "network_lost",
                    timestampNanos = SystemClock.elapsedRealtimeNanos()
                )

                val actions = luaEngine.onPropertyChange(data)

                runOnUiThread {
                    networkText.text = "Network: DISCONNECTED"
                    executeActions(actions)
                }
            }

            override fun onCapabilitiesChanged(
                network: Network,
                networkCapabilities: NetworkCapabilities
            ) {
                super.onCapabilitiesChanged(network, networkCapabilities)

                val linkDownBandwidth = networkCapabilities.linkDownstreamBandwidthKbps
                val linkUpBandwidth = networkCapabilities.linkUpstreamBandwidthKbps

                runOnUiThread {
                    networkText.text = "Network: ↓${linkDownBandwidth}kbps ↑${linkUpBandwidth}kbps"
                }
            }
        }

        try {
            connectivityManager.registerNetworkCallback(networkRequest, networkCallback)
            Log.i(TAG, "✓ Network monitoring started")
        } catch (e: Exception) {
            Log.e(TAG, "❌ Network monitoring failed: ${e.message}")
        }
    }

    // ========================================
    // PROPERTY CALLBACKS - JUST PASS TO LUA
    // ========================================

    private val ignitionCallback = object : CarPropertyManager.CarPropertyEventCallback {
        override fun onChangeEvent(property: CarPropertyValue<*>?) {
            // Kotlin just passes raw data to Lua
            val data = PropertyData(
                propertyId = VehiclePropertyIds.IGNITION_STATE,
                intValue = property?.value as? Int,
                timestampNanos = SystemClock.elapsedRealtimeNanos(),
                eventType = "property_change"
            )
            // Lua handles ALL logic
            val actions = luaEngine.onPropertyChange(data)

            // Kotlin just executes Lua's commands
            runOnUiThread {
                updateIgnitionUI(data.intValue ?: 0)
                executeActions(actions)
            }
        }

        override fun onErrorEvent(propId: Int, areaId: Int) {
            ignitionText.text = "Ignition: Error"
        }
    }

    private val speedCallback = object : CarPropertyManager.CarPropertyEventCallback {
        override fun onChangeEvent(property: CarPropertyValue<*>?) {
            // ✅ Kotlin just passes raw data to Lua
            val data = PropertyData(
                propertyId = VehiclePropertyIds.PERF_VEHICLE_SPEED,
                floatValue = property?.value as? Float,
                timestampNanos = SystemClock.elapsedRealtimeNanos(),
                eventType = "property_change"
            )

            // Lua handles ALL logic
            val actions = luaEngine.onPropertyChange(data)

            runOnUiThread {
                val speedKmh = (data.floatValue ?: 0f) * 3.6f
                speedText.text = "Speed: %.1f km/h".format(speedKmh)
                executeActions(actions)
            }
        }

        override fun onErrorEvent(propId: Int, areaId: Int) {
            speedText.text = "Speed: Error"
        }
    }

    private val gearCallback = object : CarPropertyManager.CarPropertyEventCallback {
        override fun onChangeEvent(property: CarPropertyValue<*>?) {
            val data = PropertyData(
                propertyId = VehiclePropertyIds.GEAR_SELECTION,
                intValue = property?.value as? Int,
                timestampNanos = SystemClock.elapsedRealtimeNanos(),
                eventType = "property_change"
            )

            val actions = luaEngine.onPropertyChange(data)

            runOnUiThread {
                gearText.text = "Gear: ${getGearName(data.intValue ?: 0)}"
                executeActions(actions)
            }
        }

        override fun onErrorEvent(propId: Int, areaId: Int) {
            gearText.text = "Gear: Error"
        }
    }

    private val fuelCallback = object : CarPropertyManager.CarPropertyEventCallback {
        override fun onChangeEvent(property: CarPropertyValue<*>?) {
            val data = PropertyData(
                propertyId = VehiclePropertyIds.FUEL_LEVEL,
                floatValue = property?.value as? Float,
                timestampNanos = SystemClock.elapsedRealtimeNanos(),
                eventType = "property_change"
            )

            val actions = luaEngine.onPropertyChange(data)

            runOnUiThread {
                fuelText.text = "Fuel: %.1f%%".format(data.floatValue ?: 0f)
                executeActions(actions)
            }
        }

        override fun onErrorEvent(propId: Int, areaId: Int) {
            fuelText.text = "Fuel: Error"
        }
    }

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            Log.d("onLocationChanged: ",location.longitude.toString())
            val data = PropertyData(
                propertyId = 0,
                eventType = "location_change",
                latitude = location.latitude,
                longitude = location.longitude,
                timestampNanos = SystemClock.elapsedRealtimeNanos()
            )

            val actions = luaEngine.onPropertyChange(data)

            runOnUiThread {
                locationText.text = "Loc: %.4f, %.4f".format(location.latitude, location.longitude)
                executeActions(actions)
            }


        }

        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {
            Log.d(TAG, "onStatusChanged: provider=$provider, status=$status")
        }

        override fun onProviderEnabled(provider: String) {
            Log.d(TAG, "onProviderEnabled: $provider")
        }

        override fun onProviderDisabled(provider: String) {
            Log.d(TAG, "onProviderDisabled: $provider")
        }
    }

    // ========================================
    // EXECUTE LUA ACTIONS
    // ========================================

    private fun executeActions(actions: List<LuaAction>) {
        for (action in actions) {
            when (action.type) {
                "start_speed_collection" -> {
                    speedDataBuffer.clear()
                    statusText.text = "✓ Speed collection STARTED (Lua decision)"
                    Log.d(TAG, "Lua: Start speed collection")
                }


                "stop_speed_collection" -> {
                    val reason = action.params["reason"] as? String ?: "unknown"
                    statusText.text = "✓ Speed collection STOPPED: $reason (Lua decision)"
                    Log.d(TAG, "Lua: Stop speed collection - $reason")

                    // Notify result
                    val summary = action.params["summary"] as? String ?: "No summary"
                    resultText.text = "🔔 Result: $summary"
                }

                "collect_speed_sample" -> {
                    val speed = action.params["speed"] as? Double ?: 0.0
                    val timestamp = action.params["timestamp"] as? Double ?: System.currentTimeMillis().toDouble()
                    speedDataBuffer.add(SpeedData(timestamp.toLong(), speed.toFloat()))
                }
                "update_status" -> {
                    val message = action.params["message"] as? String ?: ""
                    statusText.text = message
                }
                "log" -> {
                    val message = action.params["message"] as? String ?: ""
                    Log.d(TAG, "Lua: $message")
                }
                "broadcast_result" -> {
                    val resultType = action.params["result_type"] as? String ?: "unknown"
                    val summary = action.params["summary"] as? String ?: ""
                    broadcastResult(resultType, summary)
                }
                else -> {
                    Log.w(TAG, "Unknown action type: ${action.type}")
                }
            }
        }
    }


    private fun broadcastResult(resultType: String, summary: String) {
        val intent = Intent("com.example.cartelemetry.RESULT_AVAILABLE")
        intent.putExtra("result_type", resultType)
        intent.putExtra("summary", summary)
        intent.putExtra("timestamp", System.currentTimeMillis())
        sendBroadcast(intent)
        Log.d(TAG, "📡 Broadcast sent: $resultType (Lua requested)")
    }

    // ========================================
    // UI HELPERS
    // ========================================

    private fun updateIgnitionUI(state: Int) {
        val stateName = when (state) {
            0 -> "UNDEFINED"
            1 -> "LOCK"
            2 -> "OFF"
            3 -> "ACC"
            4 -> "ON"
            5 -> "START"
            else -> "UNKNOWN"
        }
        ignitionText.text = "Ignition: $stateName"
    }

    private fun getGearName(gear: Int): String {
        return when (gear) {
            0 -> "UNKNOWN"
            1 -> "NEUTRAL"
            2 -> "REVERSE"
            4 -> "PARK"
            8 -> "DRIVE"
            16 -> "1st"
            32 -> "2nd"
            64 -> "3rd"
            else -> "OTHER"
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)

        if (::carPropertyManager.isInitialized) {
            try {
                carPropertyManager.unregisterCallback(ignitionCallback)
                carPropertyManager.unregisterCallback(speedCallback)
                carPropertyManager.unregisterCallback(gearCallback)
                carPropertyManager.unregisterCallback(fuelCallback)
            } catch (e: Exception) {
                Log.e(TAG, "Error unregistering: ${e.message}")
            }
        }

        if (::car.isInitialized && car.isConnected) {
            car.disconnect()
        }

        if (::locationManager.isInitialized) {
            locationManager.removeUpdates(locationListener)
        }
    }

    companion object {
        private const val TAG = "CarTelemetryDemo"
    }
}