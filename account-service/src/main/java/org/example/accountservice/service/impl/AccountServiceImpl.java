package org.example.accountservice.service.impl;

import org.example.accountservice.dto.AccountDetailsDTO;
import org.example.accountservice.entity.Account;
import org.example.accountservice.kafka.AccountKafkaProducer;
import org.example.accountservice.repository.AccountRepository;
import org.example.accountservice.rest.ServiceClient;
import org.example.accountservice.service.AccountService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Slf4j
public class AccountServiceImpl implements AccountService {

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private ServiceClient serviceClient;

    @Autowired
    private AccountKafkaProducer accountKafkaProducer;

    @Autowired
    private ObjectMapper objectMapper;

    public List<Account> getAllAccounts() {
        return accountRepository.findAll();
    }

    public Account getAccountById(Long id) {
        return accountRepository.findById(id).orElseThrow(() -> new RuntimeException("Account not found"));
    }

    // In AccountService class
    public AccountDetailsDTO getAccountDetails(Long accountId) {
        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> new RuntimeException("Account not found"));

        AccountDetailsDTO dto = new AccountDetailsDTO();
        dto.setId(account.getId());
        dto.setName(account.getName());
        dto.setEmail(account.getEmail());
        dto.setSolde(account.getSolde());

        dto.setCards(serviceClient.getCardsByAccountId(accountId));
        dto.setLoans(serviceClient.getLoansByAccountId(accountId));

        return dto;
    }


    /**
     * Kafka payload sent by card/loan services (JSON string): {"accountId": 1, "delta": 1}
     */
    private record CountDeltaEvent(Long accountId, int delta) {}

    @KafkaListener(topics = "card-count", groupId = "account-service")
    @Transactional
    public void onCardCountEvent(String payload) throws Exception {
        CountDeltaEvent event = objectMapper.readValue(payload, CountDeltaEvent.class);

        Account account = accountRepository.findById(event.accountId())
                .orElseThrow(() -> new RuntimeException("Account not found: " + event.accountId()));

        int next = Math.max(0, account.getTotalCards() + event.delta());
        account.setTotalCards(next);
        accountRepository.save(account);

        log.info("[KAFKA] Updated totalCards for accountId={} -> {} (delta={})", event.accountId(), next, event.delta());
    }

    @KafkaListener(topics = "loan-count", groupId = "account-service")
    @Transactional
    public void onLoanCountEvent(String payload) throws Exception {
        CountDeltaEvent event = objectMapper.readValue(payload, CountDeltaEvent.class);

        Account account = accountRepository.findById(event.accountId())
                .orElseThrow(() -> new RuntimeException("Account not found: " + event.accountId()));

        int next = Math.max(0, account.getTotalLoans() + event.delta());
        account.setTotalLoans(next);
        accountRepository.save(account);

        log.info("[KAFKA] Updated totalLoans for accountId={} -> {} (delta={})", event.accountId(), next, event.delta());
    }

    public Account saveAccount(Account account) {
        return accountRepository.save(account);
    }

    public void deleteAccount(Long id) {
        accountKafkaProducer.sendAccountDelete(id);
        accountRepository.deleteById(id);
    }
}
