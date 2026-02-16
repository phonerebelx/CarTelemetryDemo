-- telemetry_script.lua
-- ALL LOGIC IN LUA (like real AAOS Car Telemetry)
-- Privacy delay handled by checking elapsed time on every update

-- ========================================
-- STATE MANAGEMENT (Lua maintains ALL state)
-- ========================================

local state = {
    ignition_on = false,
    previous_ignition_on = false,
    collection_active = false,

    -- Privacy delay state (AAOS approach)
    privacy_delay_duration_sec = 0,
    privacy_delay_start_time = 0,
    privacy_delay_completed = false,

    current_speed = 0,
    current_gear = 0,
    current_fuel = 0,
    current_lat = 0,
    current_lon = 0,
    network_available = false,
    in_geofence = false,

    speed_samples = {},
    last_periodic_time = 0,
    overspeed_count = 0,
    session_start_time = 0
}

-- Configuration
local config = {
    PRIVACY_DELAY_MIN_SEC = 5,   -- 5 seconds (converted from ms to seconds)
    PRIVACY_DELAY_MAX_SEC = 15,  -- 15 seconds
    OVERSPEED_THRESHOLD = 120,
    MAX_SAMPLES = 1000,
    MAX_DURATION_SEC = 3600,
    MAX_OVERSPEEDS = 10,
    PERIODIC_INTERVAL_NS = 10 * 1000000000,

    TARGET_LAT = 37.4220,
    TARGET_LON = -122.0841,
    GEOFENCE_RADIUS = 1000
}

-- VHAL Property IDs
local PROPERTY_IDS = {
    IGNITION_STATE = 289408009,
    SPEED = 291504647,
    GEAR = 289408000,
    FUEL = 291504903
}

-- ========================================
-- MAIN ENTRY POINT: All property changes come here
-- ========================================

function onPropertyChange(data)
    local actions = {}
    local property_id = data.property_id
    local event_type = data.event_type

    log("Received event: " .. event_type .. " (property: " .. property_id .. ")")

    -- Update state based on property
    if property_id == PROPERTY_IDS.IGNITION_STATE then
        actions = handleIgnitionChange(data)

    elseif property_id == PROPERTY_IDS.SPEED then
        actions = handleSpeedChange(data)

    elseif property_id == PROPERTY_IDS.GEAR then
        state.current_gear = data.int_value or 0
        actions = checkMultiPropertyConditions()

    elseif property_id == PROPERTY_IDS.FUEL then

        state.current_fuel = data.float_value or 0
        actions = checkMultiPropertyConditions()

    elseif event_type == "location_change" then
        actions = handleLocationChange(data)

    elseif event_type == "network_available" then
        state.network_available = true
        actions = evaluateCrossTriggers("network_connected")

    elseif event_type == "network_lost" then
        state.network_available = false
        actions = evaluateCrossTriggers("network_lost")
    end

    return actions
end

-- ========================================
-- IGNITION HANDLING (ALL logic in Lua)
-- ========================================

function handleIgnitionChange(data)
    local actions = {}
    local ignition_state = data.int_value or 0

    state.previous_ignition_on = state.ignition_on
    state.ignition_on = (ignition_state >= 4)  -- ON or START

    log(string.format("Ignition state: %d (ON=%s)", ignition_state, tostring(state.ignition_on)))

    -- Ignition turned ON
    if state.ignition_on and not state.previous_ignition_on then
        log("Ignition turned ON - Generating privacy delay")

        -- Generate random privacy delay (in SECONDS)
        math.randomseed(os.time() + os.clock() * 1000000)
        state.privacy_delay_duration_sec = math.random(
            config.PRIVACY_DELAY_MIN_SEC,
            config.PRIVACY_DELAY_MAX_SEC
        )

        state.privacy_delay_start_time = os.time()
        state.privacy_delay_completed = false
        state.collection_active = false

        -- ✅ Just update UI - NO "apply_privacy_delay" action
        table.insert(actions, {
            type = "update_status",
            params = {
                message = string.format("⏳ Privacy delay: %d seconds (Lua)",
                    state.privacy_delay_duration_sec)
            }
        })

        table.insert(actions, {
            type = "log",
            params = {
                message = string.format("Privacy delay started: %d seconds",
                    state.privacy_delay_duration_sec)
            }
        })

    -- Ignition turned OFF
    elseif not state.ignition_on and state.previous_ignition_on then
        log("Ignition turned OFF - Stopping collection")

        if state.collection_active then
            local stop_actions = stopCollection("ignition_off")
            for _, action in ipairs(stop_actions) do
                table.insert(actions, action)
            end
        end

        -- Reset privacy delay state
        state.privacy_delay_completed = false
        state.privacy_delay_start_time = 0
    end

    return actions
end

-- ========================================
-- SPEED HANDLING (Check privacy delay here!)
-- ========================================

function handleSpeedChange(data)
    local actions = {}
    local speed_mps = data.float_value or 0
    local speed_kmh = speed_mps * 3.6
    local timestamp = data.timestamp_nanos

    state.current_speed = speed_kmh

    -- ========================================
    -- ✅ AAOS APPROACH: Check privacy delay on every speed update
    -- ========================================
    if state.ignition_on and not state.privacy_delay_completed then
        local current_time = os.time()
        local elapsed_sec = current_time - state.privacy_delay_start_time

        if elapsed_sec >= state.privacy_delay_duration_sec then
            -- ✅ Privacy delay complete!
            state.privacy_delay_completed = true
            state.collection_active = true
            state.speed_samples = {}
            state.session_start_time = os.time()
            state.overspeed_count = 0

            table.insert(actions, {
                type = "start_speed_collection",
                params = {}
            })

            table.insert(actions, {
                type = "update_status",
                params = {
                    message = "✓ Privacy delay complete - Collection STARTED (Lua)"
                }
            })

            log(string.format("Privacy delay complete after %d seconds", elapsed_sec))
        else
            -- ⏳ Still waiting - show remaining time
            local remaining_sec = state.privacy_delay_duration_sec - elapsed_sec

            table.insert(actions, {
                type = "update_status",
                params = {
                    message = string.format("⏳ Privacy delay: %d seconds remaining (Lua)",
                        remaining_sec)
                }
            })

            -- ❌ Don't collect data yet - return early
            return actions
        end
    end

    -- ========================================
    -- Normal speed collection (after delay complete)
    -- ========================================
    if state.collection_active then
        -- Collect sample
        table.insert(state.speed_samples, {
            timestamp = timestamp,
            speed = speed_kmh
        })

        table.insert(actions, {
            type = "collect_speed_sample",
            params = {
                speed = speed_kmh,
                timestamp = timestamp
            }
        })

        -- Track overspeeds
        if speed_kmh > config.OVERSPEED_THRESHOLD then
            state.overspeed_count = state.overspeed_count + 1
        end

        -- Check stop conditions
        local should_stop, reason = checkStopConditions()
        if should_stop then
            local stop_actions = stopCollection(reason)
            for _, action in ipairs(stop_actions) do
                table.insert(actions, action)
            end
        end

        -- Real-time analysis
        if speed_kmh > 100 then
            table.insert(actions, {
                type = "update_status",
                params = {
                    message = string.format("HIGHSPEED: %.1f km/h (Lua)", speed_kmh)
                }
            })
        end
    end

    -- Time-delta periodic logging
    if state.last_periodic_time == 0 then
        state.last_periodic_time = timestamp
    else
        local elapsed = timestamp - state.last_periodic_time
        if elapsed >= config.PERIODIC_INTERVAL_NS then
            table.insert(actions, {
                type = "log",
                params = {
                    message = string.format("⏱ Periodic: %.1fs elapsed | Speed: %.1f km/h",
                        elapsed / 1000000000, speed_kmh)
                }
            })
            state.last_periodic_time = timestamp
        end
    end

    -- Cross-trigger on high speed
    if speed_kmh > 120 then
        local cross_actions = evaluateCrossTriggers("over_speed")
        for _, action in ipairs(cross_actions) do
            table.insert(actions, action)
        end
    end

    -- Check multi-property conditions
    local condition_actions = checkMultiPropertyConditions()
    for _, action in ipairs(condition_actions) do
        table.insert(actions, action)
    end

    return actions
end

-- ========================================
-- STOP CONDITIONS (Lua decides)
-- ========================================

function checkStopConditions()
    local sample_count = #state.speed_samples
    local duration = os.time() - state.session_start_time

    if sample_count >= config.MAX_SAMPLES then
        return true, "max_samples"
    end

    if duration >= config.MAX_DURATION_SEC then
        return true, "max_duration"
    end

    if state.overspeed_count >= config.MAX_OVERSPEEDS then
        return true, "safety_concern"
    end

    return false, ""
end

function stopCollection(reason)
    local actions = {}

    state.collection_active = false

    -- Generate summary
    local summary = generateSummary()

    table.insert(actions, {
        type = "stop_speed_collection",
        params = {
            reason = reason,
            summary = summary
        }
    })

    table.insert(actions, {
        type = "broadcast_result",
        params = {
            result_type = "speed_session",
            summary = summary
        }
    })

    log(string.format("Collection stopped: %s - %s", reason, summary))

    return actions
end

function generateSummary()
    if #state.speed_samples == 0 then
        return "No data collected"
    end

    local sum = 0
    local max_speed = 0
    local min_speed = state.speed_samples[1].speed

    for i = 1, #state.speed_samples do
        local speed = state.speed_samples[i].speed
        sum = sum + speed
        if speed > max_speed then max_speed = speed end
        if speed < min_speed then min_speed = speed end
    end

    local avg_speed = sum / #state.speed_samples

    return string.format(
        "Samples: %d | Avg: %.1f | Max: %.1f | Min: %.1f | Overspeeds: %d",
        #state.speed_samples, avg_speed, max_speed, min_speed, state.overspeed_count
    )
end

-- ========================================
-- MULTI-PROPERTY CONDITIONS
-- ========================================

function checkMultiPropertyConditions()
    local actions = {}

    -- Condition: Speed > 60 AND Gear >= 4 AND Fuel > 20
    if state.current_speed > 60 and state.current_gear >= 4 and state.current_fuel > 20 and state.ignition_on then
        table.insert(actions, {
            type = "log",
            params = {
                message = string.format("✓ Complex condition met: S=%.1f G=%d F=%.1f",
                    state.current_speed, state.current_gear, state.current_fuel)
            }
        })
    end

    -- Condition: Low fuel + High speed (safety)
    if state.current_fuel < 15 and state.current_speed > 80 then
        table.insert(actions, {
            type = "update_status",
            params = {
                message = "⚠️ LOW FUEL at high speed! (Lua)"
            }
        })
    end

    return actions
end

-- ========================================
-- GEOFENCING
-- ========================================

function handleLocationChange(data)
    local actions = {}

    state.current_lat = data.latitude or 0
    state.current_lon = data.longitude or 0

    local was_in_geofence = state.in_geofence
    state.in_geofence = checkGeofence()

    if state.in_geofence and not was_in_geofence then
        log("Entered geofence")
        local cross_actions = evaluateCrossTriggers("geofence_entered")
        for _, action in ipairs(cross_actions) do
            table.insert(actions, action)
        end
    elseif not state.in_geofence and was_in_geofence then
        log("Exited geofence")
    end

    return actions
end

function checkGeofence()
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

    local dist = distance(state.current_lat, state.current_lon, config.TARGET_LAT, config.TARGET_LON)
    return dist <= config.GEOFENCE_RADIUS
end

-- ========================================
-- CROSS-TRIGGER EVALUATION
-- ========================================

function evaluateCrossTriggers(trigger_type)
    local actions = {}

    log(string.format("Cross-trigger: %s", trigger_type))
    print(state.ignition_on)

    -- Network + Ignition → Enable collection
    if trigger_type == "network_connected" and state.ignition_on then

        table.insert(actions, {
            type = "log",
            params = {
                message = "Cross-trigger: Network + Ignition - Ready for collection"
            }
        })
    end

    -- Geofence + Network → Start speed collection
    if trigger_type == "geofence_entered" and state.network_available then
        table.insert(actions, {
            type = "log",
            params = {
                message = "Cross-trigger: Geofence + Network - Enhanced monitoring"
            }
        })
    end

    -- High speed → Log warning
    if trigger_type == "over_speed" then
        table.insert(actions, {
            type = "log",
            params = {
                message = string.format("Cross-trigger: Overspeed (%.1f km/h)", state.current_speed)
            }
        })
    end

    return actions
end

-- ========================================
-- STOP BUTTON HANDLER
-- ========================================

function onStopRequested()
    local actions = {}

    if state.collection_active then
        local stop_actions = stopCollection("user_requested")
        for _, action in ipairs(stop_actions) do
            table.insert(actions, action)
        end
    else
        table.insert(actions, {
            type = "update_status",
            params = {
                message = "No active collection to stop"
            }
        })
    end

    return actions
end

-- ========================================
-- UTILITY
-- ========================================

function log(message)
    print("Lua: " .. message)
end

-- Initialization
log("🎯 Telemetry script loaded - AAOS-style time checking")