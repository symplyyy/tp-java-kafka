package org.example.cardservice.service.impl;

import jakarta.transaction.Transactional;
import lombok.extern.slf4j.Slf4j;
import org.example.cardservice.entity.Card;
import org.example.cardservice.repository.CardRepository;
import org.example.cardservice.rest.AccountServiceClient;
import org.example.cardservice.service.CardService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.kafka.core.KafkaTemplate;


import java.util.List;

@Service
@Slf4j
public class CardServiceImpl implements CardService {

    @Autowired
    private CardRepository cardRepository;

    @Autowired
    private AccountServiceClient accountServiceClient;

    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    private static final String CARD_COUNT_TOPIC = "card-count";

    private void publishCardCountDelta(Long accountId, int delta) {
        try {
            String payload = objectMapper.writeValueAsString(new CardCountDeltaEvent(accountId, delta));
            kafkaTemplate.send(CARD_COUNT_TOPIC, String.valueOf(accountId), payload);
            log.info("Published card count delta event: accountId={}, delta={}", accountId, delta);
        } catch (JsonProcessingException e) {
            throw new RuntimeException("Failed to serialize Kafka event", e);
        }
    }

    /**
     * Simple event payload for Kafka: {"accountId": 1, "delta": 1}
     */
    private record CardCountDeltaEvent(Long accountId, int delta) {}

    public List<Card> getAllCards() {
        return cardRepository.findAll();
    }

    public Card getCardById(Long id) {
        return cardRepository.findById(id).orElseThrow(() -> new RuntimeException("Card not found"));
    }

    public List<Card> getCardsByAccountId(Long accountId) {
        return cardRepository.findByAccountId(accountId);
    }

    public Card saveCard(Card card) {
        if (accountServiceClient.accountExists(card.getAccountId())) {
            Card saved = cardRepository.save(card);
            publishCardCountDelta(card.getAccountId(), +1);
            return saved;
        } else {
            throw new IllegalArgumentException("Account does not exist");
        }
    }

    public void deleteCard(Long id) {
        Card card = cardRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Card not found"));
        cardRepository.deleteById(id);
        publishCardCountDelta(card.getAccountId(), -1);
    }

    @Transactional
    public void deleteCardByAccountId(Long accountId) {
        log.info("Deleting card by account id {}", accountId);
        int deletedCount = cardRepository.findByAccountId(accountId).size();
        cardRepository.deleteByAccountId(accountId);
        if (deletedCount > 0) {
            publishCardCountDelta(accountId, -deletedCount);
        }
    }
}
