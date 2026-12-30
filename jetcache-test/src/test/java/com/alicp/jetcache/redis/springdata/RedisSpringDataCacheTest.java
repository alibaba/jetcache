package com.alicp.jetcache.redis.springdata;

import com.alicp.jetcache.Cache;
import com.alicp.jetcache.LoadingCacheTest;
import com.alicp.jetcache.RefreshCacheTest;
import com.alicp.jetcache.support.Fastjson2KeyConvertor;
import com.alicp.jetcache.support.JavaValueDecoder;
import com.alicp.jetcache.support.JavaValueEncoder;
import com.alicp.jetcache.support.KryoValueDecoder;
import com.alicp.jetcache.support.KryoValueEncoder;
import com.alicp.jetcache.test.external.AbstractExternalCacheTest;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.jedis.JedisConnectionFactory;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.TimeUnit;

/**
 * Created on 2016/10/8.
 *
 * @author huangli
 */
public class RedisSpringDataCacheTest extends AbstractExternalCacheTest {

    @Test
    public void jedisTest() throws Exception {
        JedisConnectionFactory connectionFactory = new JedisConnectionFactory();
        connectionFactory.afterPropertiesSet();
        doTest(connectionFactory);
    }

    @Test
    public void lettuceTest() throws Exception {
        LettuceConnectionFactory connectionFactory =  new LettuceConnectionFactory(
                new RedisStandaloneConfiguration("127.0.0.1", 6379));
        connectionFactory.afterPropertiesSet();
        doTest(connectionFactory);
    }


    private void testPutAllPipeline(RedisConnectionFactory connectionFactory) {
        String prefix = new Random().nextInt() + ":";
        Cache<String, String> batchCache = RedisSpringDataCacheBuilder.createBuilder()
                .connectionFactory(connectionFactory)
                .keyPrefix(prefix)
                .keyConvertor(null)
                .valueEncoder(JavaValueEncoder.INSTANCE)
                .valueDecoder(JavaValueDecoder.INSTANCE)
                .putAllPipelineSize(2)
                .buildCache();
        Map<String, String> values = Map.of("a", "1", "b", "2", "c", "3", "d", "4", "e", "5");
        Assertions.assertTrue(batchCache.PUT_ALL(values, 30, TimeUnit.SECONDS).isSuccess());
        Assertions.assertEquals(values, batchCache.getAll(values.keySet()));
        try (RedisConnection con = connectionFactory.getConnection()) {
            for (String key : values.keySet()) {
                long ttl = con.keyCommands().pTtl((prefix + key).getBytes(StandardCharsets.UTF_8));
                Assertions.assertTrue(ttl > 0 && ttl <= 30000);
            }
        }
    }

    private void doTest(RedisConnectionFactory connectionFactory) throws Exception {
        testPutAllPipeline(connectionFactory);

        cache = RedisSpringDataCacheBuilder.createBuilder()
                .keyConvertor(Fastjson2KeyConvertor.INSTANCE)
                .valueEncoder(JavaValueEncoder.INSTANCE)
                .valueDecoder(JavaValueDecoder.INSTANCE)
                .connectionFactory(connectionFactory)
                .keyPrefix(new Random().nextInt() + "")
                .expireAfterWrite(500, TimeUnit.MILLISECONDS)
                .buildCache();

        baseTest();
        fastjsonKeyCoverterTest();
        expireAfterWriteTest(cache.config().getExpireAfterWriteInMillis());

        LoadingCacheTest.loadingCacheTest(RedisSpringDataCacheBuilder.createBuilder()
                .keyConvertor(Fastjson2KeyConvertor.INSTANCE)
                .valueEncoder(JavaValueEncoder.INSTANCE)
                .valueDecoder(JavaValueDecoder.INSTANCE)
                .connectionFactory(connectionFactory)
                .keyPrefix(new Random().nextInt() + ""), 0);
        RefreshCacheTest.refreshCacheTest(RedisSpringDataCacheBuilder.createBuilder()
                .keyConvertor(Fastjson2KeyConvertor.INSTANCE)
                .valueEncoder(JavaValueEncoder.INSTANCE)
                .valueDecoder(JavaValueDecoder.INSTANCE)
                .connectionFactory(connectionFactory)
                .keyPrefix(new Random().nextInt() + ""), 200, 100);


        cache = RedisSpringDataCacheBuilder.createBuilder()
                .keyConvertor(null)
                .valueEncoder(KryoValueEncoder.INSTANCE)
                .valueDecoder(KryoValueDecoder.INSTANCE)
                .connectionFactory(connectionFactory)
                .keyPrefix(new Random().nextInt() + "")
                .buildCache();
        nullKeyConvertorTest();

        int thread = 10;
        int time = 3000;
        cache = RedisSpringDataCacheBuilder.createBuilder()
                .keyConvertor(Fastjson2KeyConvertor.INSTANCE)
                .valueEncoder(KryoValueEncoder.INSTANCE)
                .valueDecoder(KryoValueDecoder.INSTANCE)
                .connectionFactory(connectionFactory)
                .keyPrefix(new Random().nextInt() + "")
                .buildCache();
        concurrentTest(thread, 500, time);
    }


}
