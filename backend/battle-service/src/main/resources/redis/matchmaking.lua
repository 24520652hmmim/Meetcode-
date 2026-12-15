-- Related keys share a Redis Cluster hash tag. Every reservation changes both users in one script.
local age, entries, holds, reservations, due, rating, python, cpp, java = unpack(KEYS)
-- Merge the old indexes without changing queue age or dropping existing reservations.
if redis.call('EXISTS', python, cpp, java) > 0 then
    redis.call('ZUNIONSTORE', rating, 4, rating, python, cpp, java, 'AGGREGATE', 'MAX')
    redis.call('DEL', python, cpp, java)
end
local op = ARGV[1]
local t = redis.call('TIME')
local now = tonumber(t[1]) * 1000 + math.floor(tonumber(t[2]) / 1000)

local function remove(id)
    redis.call('ZREM', rating, id)
    redis.call('ZREM', age, id)
    redis.call('HDEL', entries, id)
end

local function enqueue(player)
    player.language = nil
    redis.call('HSET', entries, player.user, cjson.encode(player))
    redis.call('ZADD', rating, player.rating, player.user)
    redis.call('ZADD', age, player.enqueuedAt, player.user)
end

local function get(id)
    local raw = redis.call('HGET', entries, id)
    return raw and cjson.decode(raw) or nil
end

if op == 'enqueue' then
    local id = ARGV[2]
    if redis.call('HEXISTS', holds, id) == 1 then return 'RESERVED' end
    if redis.call('HEXISTS', entries, id) == 1 then return 'QUEUED' end
    if redis.call('ZCARD', age) >= 10000 then return 'FULL' end
    enqueue({user=id, rating=tonumber(ARGV[3]), enqueuedAt=now})
    return 'QUEUED'
elseif op == 'status' then
    if redis.call('HEXISTS', holds, ARGV[2]) == 1 then return 'RESERVED' end
    if redis.call('HEXISTS', entries, ARGV[2]) == 1 then return 'QUEUED' end
    return 'IDLE'
elseif op == 'cancel' then
    if redis.call('HEXISTS', holds, ARGV[2]) == 1 then return 'RESERVED' end
    remove(ARGV[2])
    return 'IDLE'
elseif op == 'reserve' then
    local maxWait, initial, step, interval, maxRange = tonumber(ARGV[3]), tonumber(ARGV[4]),
        tonumber(ARGV[5]), tonumber(ARGV[6]), tonumber(ARGV[7])
    local function range(player)
        return math.min(maxRange, initial + math.floor(math.max(0, now - player.enqueuedAt) / interval) * step)
    end
    for _,expired in ipairs(redis.call('ZRANGEBYSCORE', age, '-inf', now - maxWait, 'LIMIT', 0, 100)) do
        remove(expired)
    end
    for _,id in ipairs(redis.call('ZRANGE', age, 0, 19)) do
        local first = get(id)
        if first and now - first.enqueuedAt < maxWait then
            local width = range(first)
            local best, gap
            local candidates = redis.call('ZREVRANGEBYSCORE', rating, first.rating, first.rating-width, 'LIMIT', 0, 51)
            for _,above in ipairs(redis.call('ZRANGEBYSCORE', rating, '(' .. first.rating, first.rating+width, 'LIMIT', 0, 50)) do
                table.insert(candidates, above)
            end
            for _,candidate in ipairs(candidates) do
                local other = candidate ~= id and get(candidate) or nil
                if other and now-other.enqueuedAt < maxWait then
                    local distance = math.abs(first.rating-other.rating)
                    if distance <= range(other) and (not best or distance < gap
                        or (distance == gap and other.enqueuedAt < best.enqueuedAt)
                        or (distance == gap and other.enqueuedAt == best.enqueuedAt and other.user < best.user)) then
                        best, gap = other, distance
                    end
                end
            end
            if best then
                local match = ARGV[2]
                local encoded = cjson.encode({id=match, first=first, second=best})
                remove(first.user)
                remove(best.user)
                redis.call('HSET', holds, first.user, match, best.user, match)
                redis.call('HSET', reservations, match, encoded)
                redis.call('ZADD', due, now + 30000, match)
                return encoded
            end
        end
    end
elseif op == 'reservation' then
    return redis.call('HGET', reservations, ARGV[2])
elseif op == 'due' then
    return cjson.encode(redis.call('ZRANGEBYSCORE', due, '-inf', now, 'LIMIT', 0, 10))
elseif op == 'release' then
    local raw = redis.call('HGET', reservations, ARGV[2])
    if not raw then return 'MISSING' end
    local match = cjson.decode(raw)
    local maxWait = tonumber(ARGV[5])
    for i,player in ipairs({match.first,match.second}) do
        if redis.call('HGET', holds, player.user) == ARGV[2] then
            redis.call('HDEL', holds, player.user)
            if ARGV[i+2] == 'true' and now-player.enqueuedAt < maxWait then enqueue(player) end
        end
    end
    redis.call('HDEL', reservations, ARGV[2])
    redis.call('ZREM', due, ARGV[2])
    return 'RELEASED'
end
return nil
