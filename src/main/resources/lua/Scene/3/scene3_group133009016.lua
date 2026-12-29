-- Reconstructed Noblesse Secret Treasury. The export names the operator and
-- equipment slots, but omits the room. Anchor both rows near port group 133009076.
windrest_treasury = true
local function placement(config, gadget, x, z)
    return {
        config_id = config, gadget_id = gadget,
        pos = { x = x, y = 208.459, z = z },
        rot = { x = 0, y = 0, z = 0 }, state = 0
    }
end

local gate = placement(16001, 70350081, 3122.336, -197.133)
gadgets = { gate }
local pickups = {}

local function reward(config, gadget, x, z)
    local item = placement(config, gadget, x, z)
    item.isOneoff = true
    item.persistent = true
    item.chestType = "windrest"
    item.rewardRegion = "mondstadt"
    item.level = 1
    item.drop_count = 1
    gadgets[#gadgets + 1] = item
    pickups[#pickups + 1] = config
end

-- Reserve the gap before the ten equipment IDs for Dust of Enlightenment.
reward(16002, 73190024, 3122.336, -197.133)
for i = 0, 4 do
    reward(16003 + i, 70217045, 3123.836, -198.633 + i * 1.4)
    reward(16008 + i, 70217045, 3120.836, -198.633 + i * 1.4)
end

-- The server validates rank and consumes seals before changing suites.
-- Earlier saves used one combined claim under 16003. Keep its receipt identity.
local function suite(ids)
    return { monsters = {}, gadgets = ids, regions = {}, triggers = {}, rand_weight = 100 }
end
init_config = { suite = 1, end_suite = 2, rand_suite = false }
suites = { suite({16001}), suite(pickups), suite({16003}) }
