package com.sportygroup.betting.settlementconsumer.consumer;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.sportygroup.betting.common.InvalidMessageException;
import com.sportygroup.betting.persistence.entity.SettlementConflictException;
import com.sportygroup.betting.common.settlement.BetSettlementMessage;
import com.sportygroup.betting.settlementconsumer.service.BetSettlementService;

import org.apache.rocketmq.client.consumer.listener.ConsumeConcurrentlyContext;
import org.apache.rocketmq.client.consumer.listener.ConsumeConcurrentlyStatus;
import org.apache.rocketmq.client.consumer.listener.MessageListenerConcurrently;
import org.apache.rocketmq.common.message.MessageExt;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class BetSettlementConsumer
        implements MessageListenerConcurrently {

    private static final Logger log =
            LoggerFactory.getLogger(BetSettlementConsumer.class);

    private final ObjectReader reader;
    private final BetSettlementService settlementService;

    public BetSettlementConsumer(
            ObjectMapper objectMapper,
            BetSettlementService settlementService) {

        this.reader = objectMapper.readerFor(BetSettlementMessage.class)
                .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .without(DeserializationFeature.ACCEPT_FLOAT_AS_INT);
        this.settlementService = settlementService;
    }

    @Override
    public ConsumeConcurrentlyStatus consumeMessage(
            List<MessageExt> messages,
            ConsumeConcurrentlyContext context) {

        for (MessageExt message : messages) {
            try {
                if (message.getBody() == null) {
                    throw new InvalidMessageException("Missing settlement payload");
                }
                BetSettlementMessage settlement = reader.readValue(message.getBody());
                settlementService.settle(settlement);
                log.info("Settlement accepted eventId={} betId={} messageId={} reconsumes={}",
                        settlement.eventId(), settlement.betId(), message.getMsgId(), message.getReconsumeTimes());
            } catch (InvalidMessageException | SettlementConflictException | JsonProcessingException ex) {
                log.warn("Permanent settlement failure topic={} key={} messageId={} reconsumes={} cause={}; requesting broker recovery",
                        message.getTopic(), message.getKeys(), message.getMsgId(), message.getReconsumeTimes(),
                        ex.getClass().getSimpleName());
                return ConsumeConcurrentlyStatus.RECONSUME_LATER;
            } catch (Exception ex) {
                log.error("Transient or unexpected settlement failure topic={} key={} messageId={} reconsumes={}",
                        message.getTopic(), message.getKeys(), message.getMsgId(), message.getReconsumeTimes(), ex);
                return ConsumeConcurrentlyStatus.RECONSUME_LATER;
            }
        }
        return ConsumeConcurrentlyStatus.CONSUME_SUCCESS;
    }
}
