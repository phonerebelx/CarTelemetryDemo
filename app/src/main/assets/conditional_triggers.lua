-- conditional_triggers.lua
-- Complete Lua implementation using TIMESTAMP-BASED time-delta triggers

-- ========================================
-- SCENARIO 1: Ignition-Based Triggering
-- ========================================
local collection_active = false
local session_start_time = 0

function shouldCollectData(ignitionOn, previousState)
    if ignitionOn and not previousState then
        collection_active = true
        session_start_time = os.time()
        print("Lua: Trigger activated - Starting collection")
        return true
    end

    if not ignitionOn and previousState then
        collection_active = false
        print("Lua:  Trigger deactivated - Stopping collection")
        return false
    end

    return collection_active
end

-- ========================================
-- SCENARIO 2: Privacy Random Delay
-- ========================================
function generatePrivacyDelay(minMs, maxMs)
    math.randomseed(os.time() + os.clock() * 1000000)
    local delay = math.random(minMs, maxMs)
    print(string.format("Lua: Privacy delay: %d ms", delay))
    return delay
end

-- ========================================
-- SCENARIO 3: Real-time Data Analysis
-- ========================================
function analyzeSpeedData(speed)
    if not collection_active then
        return ""
    end

    if speed > 120 then
        return "⚠️ OVERSPEED!"
    elseif speed > 80 then
        return "High speed"
    else
        return "Average Speed"
    end
end

-- ========================================
-- SCENARIO 4: Session Summary Generation
-- ========================================
function generateSessionSummary(speeds)
    if #speeds == 0 then
        return "No data collected"
    end

    local sum = 0
    local max_speed = 0
    local min_speed = speeds[1]
    local overspeed_count = 0

    for i = 1, #speeds do
        sum = sum + speeds[i]
        if speeds[i] > max_speed then
            max_speed = speeds[i]
        end
        if speeds[i] < min_speed then
            min_speed = speeds[i]
        end
        if speeds[i] > 120 then
            overspeed_count = overspeed_count + 1
        end
    end

    local avg_speed = sum / #speeds

    return string.format(
        "Samples: %d | Avg: %.1f | Max: %.1f | Min: %.1f | Overspeeds: %d",
        #speeds, avg_speed, max_speed, min_speed, overspeed_count
    )
end

-- ========================================
-- SCENARIO 5: Complex Multi-Property Conditions
-- ========================================
function evaluateComplexCondition(speed, gear, fuel, ignitionOn)
    if speed > 60 and gear >= 4 and fuel > 20 and ignitionOn then
        print(string.format("Lua: ✓ Complex condition met: speed=%d, gear=%d, fuel=%d", speed, gear, fuel))
        return true
    end

    if speed < 20 and gear == 1 and ignitionOn then
        return true
    end

    if fuel < 15 and speed > 80 then
        print("Lua: ⚠️ LOW FUEL at high speed!")
        return true
    end

    return false
end

-- ========================================
-- SCENARIO 6: TIME-DELTA TRIGGERS (Timestamp-Based)
-- NO HANDLER - Pure Lua timestamp math
-- ========================================

-- Periodic collection state
local last_periodic_publish = 0
local PERIODIC_INTERVAL_NS = 10 * 1000000000  -- 10 seconds (use 100 for production)

-- Sustained overspeed state
local overspeed_start_time = nil
local OVERSPEED_THRESHOLD_KMH = 80
local OVERSPEED_DURATION_NS = 30 * 1000000000  -- 30 seconds

-- Fuel monitoring state
local low_fuel_start_time = nil
local LOW_FUEL_THRESHOLD = 20
local LOW_FUEL_DURATION_NS = 30 * 1000000000  -- 30 seconds

function processVehiclePropertyWithTime(data)
    local property_id = data.vehicle_property_id
    local value = data.float_values[1]
    local timestamp = data.timestamp_nanos

    -- Convert speed from m/s to km/h
    local speed_kmh = value * 3.6

    -- TRIGGER 1: Periodic publish every N seconds
    if last_periodic_publish == 0 then
        last_periodic_publish = timestamp
        return string.format("⏱ Time-delta tracking started at %.2f km/h", speed_kmh)
    end

    local elapsed_ns = timestamp - last_periodic_publish
    local elapsed_seconds = elapsed_ns / 1000000000

    if elapsed_ns >= PERIODIC_INTERVAL_NS then
        last_periodic_publish = timestamp
        return string.format("⏱ PERIODIC: %.1fs elapsed | Speed: %.1f km/h",
            elapsed_seconds, speed_kmh)
    end

    -- TRIGGER 2: Sustained overspeed detection
    if speed_kmh > OVERSPEED_THRESHOLD_KMH then
        if overspeed_start_time == nil then
            overspeed_start_time = timestamp
            return string.format("🚨 Overspeed started: %.1f km/h", speed_kmh)
        else
            local overspeed_duration = timestamp - overspeed_start_time
            local duration_seconds = overspeed_duration / 1000000000

            if overspeed_duration >= OVERSPEED_DURATION_NS then
                overspeed_start_time = timestamp  -- Reset to avoid spam
                return string.format("⚠️ ALERT: Sustained overspeed for %.1f seconds at %.1f km/h!",
                    duration_seconds, speed_kmh)
            end
        end
    else
        if overspeed_start_time ~= nil then
            local overspeed_duration = timestamp - overspeed_start_time
            print(string.format("Lua: Overspeed ended after %.1f seconds",
                overspeed_duration / 1000000000))
            overspeed_start_time = nil
        end
    end

    return ""
end

function processFuelWithTime(data)
    local fuel_percent = data.fuel_percent
    local timestamp = data.timestamp_nanos

    -- TRIGGER 3: Low fuel sustained condition
    if fuel_percent < LOW_FUEL_THRESHOLD then
        if low_fuel_start_time == nil then
            low_fuel_start_time = timestamp
            print(string.format("Lua: ⚠️ Low fuel started: %.1f%%", fuel_percent))
        else
            local low_fuel_duration = timestamp - low_fuel_start_time
            local duration_seconds = low_fuel_duration / 1000000000

            if low_fuel_duration >= LOW_FUEL_DURATION_NS then
                low_fuel_start_time = timestamp  -- Reset
                return string.format("🚨 CRITICAL: Low fuel (%.1f%%) for %.1f seconds!",
                    fuel_percent, duration_seconds)
            end
        end
    else
        low_fuel_start_time = nil
    end

    return ""
end

-- ========================================
-- SCENARIO 6B: Timed Collection (Missing Functions!)
-- ========================================
local timed_samples = {}
local MAX_TIMED_SAMPLES = 20  -- Collect 20 samples then stop

function shouldContinueTimedCollection(sampleCount)
    if sampleCount >= MAX_TIMED_SAMPLES then
        print(string.format("Lua: Timed collection complete: %d samples", sampleCount))
        return false
    end
    return true
end

function generateTimedCollectionReport(speeds, fuels)
    if #speeds == 0 then
        return "No timed data"
    end

    local speed_sum = 0
    local fuel_sum = 0

    for i = 1, #speeds do
        speed_sum = speed_sum + speeds[i]
        fuel_sum = fuel_sum + fuels[i]
    end

    local avg_speed = speed_sum / #speeds
    local avg_fuel = fuel_sum / #fuels
    local fuel_consumption = fuels[1] - fuels[#fuels]  -- Fuel used during period

    return string.format(
        "Timed Report: %d samples | Avg Speed: %.1f km/h | Avg Fuel: %.1f%% | Consumed: %.1f%%",
        #speeds, avg_speed, avg_fuel, fuel_consumption
    )
end

-- ========================================
-- SCENARIO 7: Geofencing
-- ========================================
function checkGeofence(currentLat, currentLon, targetLat, targetLon, radiusMeters)
    local function distance(lat1, lon1, lat2, lon2)
        local R = 6371000
        local dLat = math.rad(lat2 - lat1)
        local dLon = math.rad(lon2 - lon1)

        local a = math.sin(dLat/2) * math.sin(dLat/2) +
                  math.cos(math.rad(lat1)) * math.cos(math.rad(lat2)) *
                  math.sin(dLon/2) * math.sin(dLon/2)

        local c = 2 * math.atan2(math.sqrt(a), math.sqrt(1-a))
        return R * c
    end

    local dist = distance(currentLat, currentLon, targetLat, targetLon)
    local inGeofence = dist <= radiusMeters

    if inGeofence then
        print(string.format("Lua: 📍 Inside geofence: %.0f meters from target", dist))
    end

    return inGeofence
end

-- ========================================
-- SCENARIO 8: Cross-Trigger Evaluation (Lua Decides Actions)
-- ========================================
function evaluateCrossTrigger(state)
    local trigger = state.trigger_type
    local ignition_on = state.ignition_on
    local network_connected = state.network_connected
    local in_geofence = state.in_geofence
    local speed = state.current_speed
    local collecting_speed = state.is_collecting_speed
    local collecting_network = state.is_collecting_network

    print(string.format("Lua:  Evaluating trigger '%s' | Ignition: %s | Network: %s | Speed: %d",
        trigger, tostring(ignition_on), tostring(network_connected), speed))

    -- Network Connected + Ignition ON → Start Network Collection
    if trigger == "network_connected" then
        if ignition_on and not collecting_network then
            print("Lua:  Action: START network collection")
            return "start_network_collection"
        end
        return "none"
    end

    -- Network Lost → Stop Network Collection
    if trigger == "network_lost" then
        if collecting_network then
            print("Lua:  Action: STOP network collection")
            return "stop_network_collection"
        end
        return "none"
    end

    -- Geofence Entered + Network Available → Start Speed Collection
    if trigger == "geofence_entered" then
        if network_connected and not collecting_speed then
            print("Lua:  Action: START speed collection")
            return "start_speed_collection"
        end
        return "none"
    end

    -- High Speed → Start Network Monitoring
    if trigger == "high_speed" then
        if speed > 100 and ignition_on and not collecting_network then
            print(string.format("Lua: Action: START network monitoring (speed: %d)", speed))
            return "start_network_collection"
        end
        return "none"
    end

    return "none"
end

-- ========================================
-- SCENARIO 9: Stop Conditions
-- ========================================
function shouldStopCollection(sampleCount, duration_seconds, overspeedCount)
    -- Stop after 1000 samples
    if sampleCount >= 1000 then
        print("Lua:  Stop condition: Max samples reached")
        return true, "max_samples"
    end

    -- Stop after 1 hour
    if duration_seconds >= 3600 then
        print("Lua:  Stop condition: Max duration reached")
        return true, "max_duration"
    end

    -- Stop after 10 overspeed events (safety concern)
    if overspeedCount >= 10 then
        print("Lua:  Stop condition: Too many overspeed events")
        return true, "safety_concern"
    end

    return false, ""
end

-- ========================================
-- State Reset Function
-- ========================================
function resetState()
    last_periodic_publish = 0
    overspeed_start_time = nil
    low_fuel_start_time = nil
    collection_active = false
    timed_samples = {}
    print("Lua: 🔄 State reset")
end

print("Lua: 🎯 All trigger functions loaded successfully")