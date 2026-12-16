package com.sportygroup.betting.eventconsumer.config;

import org.apache.rocketmq.client.producer.DefaultMQProducer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RocketMqProducerConfiguration {

    @Bean(
            initMethod = "start",
            destroyMethod = "shutdown"
    )
    public DefaultMQProducer rocketMqProducer(
            @Value("${rocketmq.name-server}")
            String nameServer,

            @Value("${rocketmq.producer-group}")
            String producerGroup) {

        DefaultMQProducer producer =
                new DefaultMQProducer(producerGroup);

        producer.setNamesrvAddr(nameServer);
        producer.setSendMsgTimeout(5000);
        producer.setRetryTimesWhenSendFailed(2);

        return producer;
    }
}