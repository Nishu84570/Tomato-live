package Tomato_live.ratelimit;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;

import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

import java.util.HexFormat;
import java.util.List;

@Service
public class RedisRateLimiter {

    private static final String KEY_PREFIX =
            "tomato:ratelimit:v1:";


    private static final String LUA_SCRIPT = """

            local current = redis.call('GET', KEYS[1])

            local limit = tonumber(ARGV[1])

            local window = tonumber(ARGV[2])

            if not current then

                redis.call(
                    'SET',
                    KEYS[1],
                    1,
                    'EX',
                    window
                )

                return {1, limit - 1, window}

            end

            local count = tonumber(current)

            local ttl = redis.call('TTL', KEYS[1])

            if ttl < 0 then

                redis.call('EXPIRE', KEYS[1], window)

                ttl = window

            end

            if count >= limit then

                return {0, 0, math.max(ttl, 1)}

            end

            count = redis.call('INCR', KEYS[1])

            return {

                1,

                math.max(limit - count, 0),

                math.max(ttl, 1)

            }

            """;


    private final StringRedisTemplate redisTemplate;

    private final DefaultRedisScript<List> script;


    public RedisRateLimiter(
            StringRedisTemplate redisTemplate
    ) {

        this.redisTemplate = redisTemplate;

        this.script = new DefaultRedisScript<>();

        this.script.setScriptText(LUA_SCRIPT);

        this.script.setResultType(List.class);
    }


    public RateLimitResult check(

            String bucket,

            String identity,

            int limit,

            int windowSeconds

    ) {

        if (limit <= 0 || windowSeconds <= 0) {

            throw new IllegalArgumentException(
                    "Invalid rate limit configuration"
            );
        }


        String key = KEY_PREFIX

                + bucket

                + ":"

                + hashIdentity(identity);


        List<?> result = redisTemplate.execute(

                script,

                List.of(key),

                String.valueOf(limit),

                String.valueOf(windowSeconds)
        );


        if (result == null || result.size() != 3) {

            throw new IllegalStateException(
                    "Invalid Redis rate limit response"
            );
        }


        boolean allowed =

                ((Number) result.get(0)).longValue() == 1;


        long remaining =

                ((Number) result.get(1)).longValue();


        long retryAfterSeconds =

                ((Number) result.get(2)).longValue();


        return new RateLimitResult(

                allowed,

                limit,

                remaining,

                retryAfterSeconds
        );
    }


    private String hashIdentity(String identity) {

        try {

            MessageDigest digest =

                    MessageDigest.getInstance("SHA-256");


            byte[] hashed = digest.digest(

                    identity.getBytes(StandardCharsets.UTF_8)
            );


            return HexFormat.of().formatHex(hashed);

        } catch (NoSuchAlgorithmException exception) {

            throw new IllegalStateException(

                    "SHA-256 unavailable",

                    exception
            );
        }
    }


    public record RateLimitResult(

            boolean allowed,

            int limit,

            long remaining,

            long retryAfterSeconds

    ) {
    }
}