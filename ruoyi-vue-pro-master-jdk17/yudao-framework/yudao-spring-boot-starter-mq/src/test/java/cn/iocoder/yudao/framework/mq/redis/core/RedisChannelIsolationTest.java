package cn.iocoder.yudao.framework.mq.redis.core;

import cn.iocoder.yudao.framework.mq.redis.config.YudaoRedisMQConsumerAutoConfiguration;
import cn.iocoder.yudao.framework.mq.redis.config.YudaoRedisMQProducerAutoConfiguration;
import cn.iocoder.yudao.framework.mq.redis.core.pubsub.AbstractRedisChannelMessage;
import cn.iocoder.yudao.framework.mq.redis.core.pubsub.AbstractRedisChannelMessageListener;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.util.ByteArrayWrapper;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class RedisChannelIsolationTest {
    public static class ChangedMessage extends AbstractRedisChannelMessage {
        public String getValue() { return "changed"; }
    }

    public static class ChangedListener extends AbstractRedisChannelMessageListener<ChangedMessage> {
        @Override public void onMessage(ChangedMessage message) { }
    }

    @Test
    void producerAndConsumerUseTheSameProjectChannel() {
        var redis = mock(StringRedisTemplate.class);
        when(redis.getRequiredConnectionFactory()).thenReturn(mock(RedisConnectionFactory.class));
        var template = new YudaoRedisMQProducerAutoConfiguration().redisMQTemplate(redis, List.of(), "qgq:");
        template.send(new ChangedMessage());
        verify(redis).convertAndSend(eq("qgq:ChangedMessage"), anyString());
        verify(redis, never()).convertAndSend(eq("ChangedMessage"), any());

        var container = new YudaoRedisMQConsumerAutoConfiguration()
                .redisMessageListenerContainer(template, List.of(new ChangedListener()));
        var channels = (Map<?, ?>) ReflectionTestUtils.getField(container, "channelMapping");
        assertNotNull(channels);
        assertEquals(1, channels.size());
        var key = (ByteArrayWrapper) channels.keySet().iterator().next();
        assertEquals("qgq:ChangedMessage", new String(key.getArray(), StandardCharsets.UTF_8));
    }

    @Test
    void emptyPrefixPreservesExistingChannels() {
        var redis = mock(StringRedisTemplate.class);
        new RedisMQTemplate(redis).send(new ChangedMessage());
        verify(redis).convertAndSend(eq("ChangedMessage"), anyString());
    }
}
