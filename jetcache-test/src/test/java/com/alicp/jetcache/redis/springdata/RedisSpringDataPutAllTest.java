package com.alicp.jetcache.redis.springdata;

import com.alicp.jetcache.Cache;
import com.alicp.jetcache.CacheResultCode;
import com.alicp.jetcache.support.JavaValueDecoder;
import com.alicp.jetcache.support.JavaValueEncoder;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisClusterConnection;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;

import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RedisSpringDataPutAllTest {

    private Cache<String, String> cache(RedisConnection connection, int batchSize) {
        RedisConnectionFactory factory = mock(RedisConnectionFactory.class);
        when(factory.getConnection()).thenReturn(connection);
        return RedisSpringDataCacheBuilder.createBuilder()
                .connectionFactory(factory)
                .keyPrefix("test:")
                .valueEncoder(JavaValueEncoder.INSTANCE)
                .valueDecoder(JavaValueDecoder.INSTANCE)
                .putAllPipelineSize(batchSize)
                .expireAfterWrite(5, TimeUnit.SECONDS)
                .buildCache();
    }

    @Test
    void countsRepliesAcrossFullAndPartialBatches() {
        RedisConnection con = mock(RedisConnection.class);
        when(con.closePipeline()).thenReturn(List.of(true, false)).thenReturn(List.of(true, true))
                .thenReturn(List.of(true));
        Map<String, String> values = Map.of("a", "1", "b", "2", "c", "3", "d", "4", "e", "5");

        assertEquals(CacheResultCode.PART_SUCCESS, cache(con, 2).PUT_ALL(values).getResultCode());
        verify(con, times(3)).openPipeline();
        verify(con, times(3)).closePipeline();
        verify(con, times(5)).pSetEx(any(), eq(5000L), any());
        verify(con).close();
    }

    @Test
    void acceptsRawStatusRepliesWithResultConversionDisabled() {
        RedisConnection con = mock(RedisConnection.class);
        when(con.closePipeline()).thenReturn(List.of("OK", "OK"));
        assertEquals(CacheResultCode.SUCCESS, cache(con, 2).PUT_ALL(Map.of("a", "1", "b", "2")).getResultCode());
    }

    @Test
    void missingRepliesDoNotReportSuccessOrRetryWrites() {
        RedisConnection con = mock(RedisConnection.class);
        when(con.closePipeline()).thenReturn(List.of(true));
        assertEquals(CacheResultCode.FAIL, cache(con, 2).PUT_ALL(Map.of("a", "1", "b", "2")).getResultCode());
        verify(con, times(2)).pSetEx(any(), eq(5000L), any());
        verify(con).closePipeline();
        verify(con).close();
    }

    @Test
    void smallMapsAndDisabledPipelinesUseImmediateReplies() {
        Map<String, String> values = Map.of("a", "1", "b", "2");
        for (int size : new int[]{0, 1, 3}) {
            RedisConnection con = mock(RedisConnection.class);
            when(con.pSetEx(any(), eq(5000L), any())).thenReturn(true);
            assertEquals(CacheResultCode.SUCCESS, cache(con, size).PUT_ALL(values).getResultCode());
            verify(con, never()).openPipeline();
        }
    }

    @Test
    void closesThePipelineEvenWhenEnqueuingFails() {
        RedisConnection con = mock(RedisConnection.class);
        when(con.pSetEx(any(), eq(5000L), any())).thenReturn(null).thenThrow(new IllegalStateException());
        assertEquals(CacheResultCode.FAIL, cache(con, 2).PUT_ALL(Map.of("a", "1", "b", "2")).getResultCode());
        verify(con).closePipeline();
        verify(con).close();
    }

    @Test
    void keepsExistingPipelinesTransactionsAndClusterConnectionsOnTheDirectPath() {
        RedisConnection pipelined = mock(RedisConnection.class);
        when(pipelined.isPipelined()).thenReturn(true);
        RedisConnection queued = mock(RedisConnection.class);
        when(queued.isQueueing()).thenReturn(true);
        for (RedisConnection con : List.of(pipelined, queued, mock(RedisClusterConnection.class))) {
            cache(con, 2).PUT_ALL(Map.of("a", "1", "b", "2"));
            verify(con, times(2)).pSetEx(any(), eq(5000L), any());
            verify(con, never()).openPipeline();
            verify(con, never()).closePipeline();
        }
    }
}
