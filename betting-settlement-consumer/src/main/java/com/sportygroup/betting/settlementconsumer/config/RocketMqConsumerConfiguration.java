package com.sportygroup.betting.settlementconsumer.config;

import com.sportygroup.betting.settlementconsumer.consumer.BetSettlementConsumer;

import org.apache.rocketmq.client.consumer.DefaultMQPushConsumer;
import org.apache.rocketmq.client.exception.MQClientException;
import org.apache.rocketmq.common.consumer.ConsumeFromWhere;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RocketMqConsumerConfiguration {

    @Bean(
            initMethod = "start",
            destroyMethod = "shutdown"
    )
    public DefaultMQPushConsumer rocketMqConsumer(
            BetSettlementConsumer listener,

            @Value("${rocketmq.name-server}")
            String nameServer,

            @Value("${rocketmq.consumer-group}")
            String consumerGroup,

            @Value("${rocketmq.settlement-topic}")
            String topic) throws MQClientException {

        DefaultMQPushConsumer consumer =
                new DefaultMQPushConsumer(consumerGroup);

        consumer.setNamesrvAddr(nameServer);

        consumer.setConsumeFromWhere(
                ConsumeFromWhere.CONSUME_FROM_FIRST_OFFSET
        );

        consumer.setConsumeThreadMin(2);
        consumer.setConsumeThreadMax(4);

        consumer.setConsumeMessageBatchMaxSize(1);
        consumer.setMaxReconsumeTimes(3);

        consumer.subscribe(topic, "*");
        consumer.registerMessageListener(listener);

        return consumer;
    }
}