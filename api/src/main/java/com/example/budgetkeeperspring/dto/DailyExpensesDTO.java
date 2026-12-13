package com.example.budgetkeeperspring.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

@Data
@AllArgsConstructor
public class DailyExpensesDTO {

    private Integer day;
    private BigDecimal amount;
    // sorted by amount, largest first
    private List<Item> expenses;

    // automatic: recurring planned payment or transfer to an own account, not a purchase
    public record Item(String title, BigDecimal amount, boolean automatic, String note) {
    }
}
