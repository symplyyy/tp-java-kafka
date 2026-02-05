package org.example.loansservice.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;

import org.example.loansservice.entity.Loan;
import org.example.loansservice.repository.LoanRepository;
import org.example.loansservice.rest.AccountServiceClient;
import org.example.loansservice.service.LoanService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@Slf4j
public class LoanServiceImpl implements LoanService {

    @Autowired
    private LoanRepository loanRepository;

    @Autowired
    private AccountServiceClient accountServiceClient;

    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    private static final String LOAN_COUNT_TOPIC = "loan-count";

    private void publishLoanCountDelta(Long accountId, int delta) {
        try {
            String payload = objectMapper.writeValueAsString(new LoanCountDeltaEvent(accountId, delta));
            kafkaTemplate.send(LOAN_COUNT_TOPIC, String.valueOf(accountId), payload);
            log.info("Published loan count delta event: accountId={}, delta={}", accountId, delta);
        } catch (JsonProcessingException e) {
            throw new RuntimeException("Failed to serialize Kafka event", e);
        }
    }

    /**
     * Simple event payload for Kafka: {"accountId": 1, "delta": 1}
     */
    private record LoanCountDeltaEvent(Long accountId, int delta) {}

    public List<Loan> getAllLoans() {
        return loanRepository.findAll();
    }

    public Loan getLoanById(Long id) {
        return loanRepository.findById(id).orElseThrow(() -> new RuntimeException("Loan not found"));
    }

    public List<Loan> getLoansByAccountId(Long accountId) {
        return loanRepository.findByAccountId(accountId);
    }

    public Loan saveLoan(Loan loan) {
        if (accountServiceClient.accountExists(loan.getAccountId())) {
            Loan saved = loanRepository.save(loan);
            publishLoanCountDelta(loan.getAccountId(), +1);
            return saved;
        } else {
            throw new RuntimeException("Account does not exist");
        }
    }

    public void deleteLoan(Long id) {
        Loan loan = loanRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Loan not found"));
        loanRepository.deleteById(id);
        publishLoanCountDelta(loan.getAccountId(), -1);
    }
}

