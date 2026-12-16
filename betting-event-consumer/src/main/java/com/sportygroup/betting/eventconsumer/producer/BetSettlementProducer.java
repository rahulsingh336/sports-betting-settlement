package com.sportygroup.betting.eventconsumer.producer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sportygroup.betting.common.settlement.BetSettlementMessage;

import org.apache.rocketmq.client.producer.DefaultMQProducer;
import org.apache.rocketmq.client.producer.SendResult;
import org.apache.rocketmq.client.producer.SendStatus;
import org.apache.rocketmq.common.message.Message;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class BetSettlementProducer {

    private static final Logger log =
            LoggerFactory.getLogger(BetSettlementProducer.class);

    private final DefaultMQProducer producer;
    private final ObjectMapper objectMapper;
    private final String topic;

    public BetSettlementProducer(
            DefaultMQProducer producer,
            ObjectMapper objectMapper,
            @Value("${rocketmq.settlement-topic}") String topic) {

        this.producer = producer;
        this.objectMapper = objectMapper;
        this.topic = topic;
    }

    public void publish(BetSettlementMessage settlement) {

        try {

            byte[] payload =
                    objectMapper.writeValueAsBytes(settlement);

            Message message = new Message(
                    topic,
                    payload
            );

            message.setKeys(
                    String.valueOf(settlement.betId())
            );

            SendResult result = producer.send(message);

            if (result.getSendStatus() != SendStatus.SEND_OK) {
                throw new IllegalStateException(
                        "RocketMQ publication failed: "
                                + result.getSendStatus()
                );
            }

            log.info(
                    "Settlement message published: topic={}, eventId={}, betId={}, status={}, messageId={}",
                    topic, settlement.eventId(),
                    settlement.betId(),
                    settlement.status(),
                    result.getMsgId()
            );

        } catch (InterruptedException ex) {

            Thread.currentThread().interrupt();

            throw new IllegalStateException(
                    "Settlement publication interrupted", ex
            );

        } catch (Exception ex) {

            throw new IllegalStateException(
                    "Failed to publish settlement for bet "
                            + settlement.betId(),
                    ex
            );
        }
    }
}
