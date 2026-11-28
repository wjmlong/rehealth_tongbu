-- Redis server time keeps all application replicas on one rolling window.
local clock = redis.call('TIME')
local now = tonumber(clock[1]) * 1000 + math.floor(tonumber(clock[2]) / 1000)
local window = tonumber(ARGV[3])
for _, key in ipairs(KEYS) do
    redis.call('ZREMRANGEBYSCORE', key, '-inf', now - window)
end
if redis.call('ZCARD', KEYS[2]) >= tonumber(ARGV[5]) then return 0 end
local key = KEYS[2]
if ARGV[1] == 'attempt' then
    key = KEYS[1]
    if redis.call('ZCARD', key) >= tonumber(ARGV[4]) then return 0 end
end
redis.call('ZADD', key, now, ARGV[2])
redis.call('PEXPIRE', key, window)
return 1
