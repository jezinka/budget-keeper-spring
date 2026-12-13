package com.example.budgetkeeperspring.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;
import lombok.*;
import org.apache.commons.lang3.StringUtils;
import org.hibernate.annotations.*;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;

@SQLDelete(sql = "UPDATE expense SET deleted = true WHERE id=? and version = ?")
@Where(clause = "deleted=false")
@Getter
@Setter
@Builder
@Entity
@NoArgsConstructor
@AllArgsConstructor
public class Expense implements Serializable {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO, generator = "native")
    @GenericGenerator(name = "native", strategy = "native")
    private Long id;

    @Version
    private Integer version;

    @PastOrPresent
    @NotNull
    private LocalDate transactionDate;

    @Size(max = 200)
    @Column(length = 200)
    private String title;

    private String payee;

    @NotNull
    @Digits(integer = 5, fraction = 2)
    private BigDecimal amount;

    @ManyToOne()
    @Fetch(FetchMode.JOIN)
    private Category category;

    @Builder.Default
    private boolean deleted = Boolean.FALSE;

    @Builder.Default
    private Boolean manually = Boolean.FALSE;

    @Builder.Default
    private boolean automaticCategory = Boolean.FALSE;

    @Builder.Default
    private boolean excludedFromPlan = Boolean.FALSE;

    private String note;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn
    private Account sourceAccount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn
    private Account destinationAccount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn
    private Beneficiary beneficiary;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "planned_expense_id")
    private PlannedExpense plannedExpense;


    public String getCategoryName() {
        if (category != null) {
            return category.getName();
        }
        return StringUtils.EMPTY;
    }

    public int getTransactionDay() {
        if (transactionDate != null) {
            return transactionDate.getDayOfMonth();
        }
        return -1;
    }

    public String getDisplayName() {
        return title != null ? title : payee != null ? payee : getCategoryName();
    }

    public int getTransactionMonth() {
        if (transactionDate != null) {
            return transactionDate.getMonthValue();
        }
        return -1;
    }

    public int getTransactionYear() {
        if (transactionDate != null) {
            return transactionDate.getYear();
        }
        return -1;
    }
}
