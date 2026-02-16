package com.example.cartelemetrydemo.lua


data class PropertyData(
    val propertyId: Int,
    val intValue: Int? = null,
    val floatValue: Float? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val timestampNanos: Long,
    val eventType: String  // "property_change", "network_available", "location_change", etc.
)

data class LuaAction(
    val type: String,  // "start_speed_collection", "stop_speed_collection", "apply_privacy_delay", etc.
    val params: Map<String, Any> = emptyMap()
)