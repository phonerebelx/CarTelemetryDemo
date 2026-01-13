-- telemetry_rules.lua

-- Speed evaluation
function evaluateSpeed(speed)
    if speed > 120 then
        return "Overspeed Warning!"
    elseif speed > 80 then
        return "High Speed"
    else
        return "Speed Normal"
    end
end

-- NEW: Fuel evaluation
function evaluateFuel(fuelPercent)
    if fuelPercent < 10 then
        return "CRITICAL FUEL!"
    elseif fuelPercent < 25 then
        return "Low Fuel Warning"
    else
        return ""  -- No warning
    end
end