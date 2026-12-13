package com.example.budgetkeeperspring.repository;

import com.example.budgetkeeperspring.dto.PieChartExpenseDto;
import com.example.budgetkeeperspring.entity.Account;
import com.example.budgetkeeperspring.entity.Expense;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Repository
public interface ExpenseRepository extends JpaRepository<Expense, Long> {

    @Query("select e from Expense e left join fetch e.category c where e.transactionDate between :begin and :end")
    List<Expense> findAllByTransactionDateBetween(@Param("begin") LocalDate begin, @Param("end") LocalDate end);

    @Query("select e from Expense e left join fetch e.category c order by e.transactionDate desc")
    List<Expense> findAllByOrderByTransactionDateDesc();

    // keeps uncategorised expenses; fetches plannedExpense for ExpenseService.isAutomatic
    @Query("select e from Expense e left join fetch e.category c left join fetch e.plannedExpense where e.transactionDate between :begin and :end and (c is null or c.level is null or c.level not in (:excludedLevels))")
    List<Expense> findAllByTransactionDateBetweenWithoutLevels(LocalDate begin, LocalDate end, @Param("excludedLevels") List<Integer> excludedLevels);

    List<Expense> findAllByAmountAndTransactionDateBetween(BigDecimal amount, LocalDate begin, LocalDate end);

    @Query("select new com.example.budgetkeeperspring.dto.PieChartExpenseDto(cl.name, sum(e.amount)) from Expense e " +
            "left join e.category c " +
            "left join CategoryLevel cl on c.level = cl.level " +
            "where e.transactionDate between :begin and :end " +
            "and c.level not in (:excludedLevels) " +
            "group by c.level, cl.name order by c.level")
    List<PieChartExpenseDto> findSumAmountGroupedByCategoryLevelWithExclusion(@Param("begin") LocalDate begin, @Param("end") LocalDate end, @Param("excludedLevels") List<Integer> excludedLevels);

    @Query("select new com.example.budgetkeeperspring.dto.PieChartExpenseDto(cl.name, sum(e.amount)) from Expense e " +
            "left join e.category c " +
            "left join CategoryLevel cl on c.level = cl.level " +
            "where e.transactionDate between :begin and :end " +
            "and c.level in (:levels) " +
            "group by c.level, cl.name order by c.level")
    List<PieChartExpenseDto> findSumAmountGroupedByCategoryLevelForLevels(@Param("begin") LocalDate begin, @Param("end") LocalDate end, @Param("levels") List<Integer> levels);

    @Query("select e from Expense e left join fetch e.category c where c.name in (:categoryNames)")
    List<Expense> findAllByCategoryNameIn(@Param("categoryNames") List<String> categoryNames);

    @Query("select c.name, c.level, year(e.transactionDate), month(e.transactionDate), sum(e.amount) from Expense e " +
            "join e.category c " +
            "where e.amount < 0 and c.level >= 0 and c.level not in (:excludedLevels) " +
            "group by c.name, c.level, year(e.transactionDate), month(e.transactionDate)")
    List<Object[]> sumNegativeAmountByCategoryAndMonth(@Param("excludedLevels") List<Integer> excludedLevels);

    @Query("select e.destinationAccount.id, sum(abs(e.amount)) from Expense e where e.destinationAccount is not null group by e.destinationAccount.id")
    List<Object[]> sumAmountByDestinationAccount();

    @Query("select e.sourceAccount.id, sum(abs(e.amount)) from Expense e where e.sourceAccount is not null group by e.sourceAccount.id")
    List<Object[]> sumAmountBySourceAccount();

    @Query("select e from Expense e where e.sourceAccount = :account or e.destinationAccount = :account")
    List<Expense> findAllByAccount(@Param("account") Account account);

    @Query("select e from Expense e left join fetch e.category where e.plannedExpense.plan.id = :planId")
    List<Expense> findAllByPlannedExpensePlanId(@Param("planId") Integer planId);

    @Query("select e from Expense e left join fetch e.category left join fetch e.plannedExpense where e.transactionDate between :begin and :end and e.plannedExpense is null")
    List<Expense> findAllUnplannedByTransactionDateBetween(@Param("begin") LocalDate begin, @Param("end") LocalDate end);

    @Query("select e from Expense e left join fetch e.category left join fetch e.plannedExpense pe left join fetch pe.plan where e.transactionDate between :begin and :end and pe.plan.id = :planId")
    List<Expense> findAllPlannedByTransactionDateBetweenAndPlanId(@Param("begin") LocalDate begin, @Param("end") LocalDate end, @Param("planId") Integer planId);

    @Query("select e from Expense e left join fetch e.category left join fetch e.plannedExpense pe left join fetch pe.plan where e.transactionDate between :begin and :end and pe.plan.id in (:planIds)")
    List<Expense> findAllPlannedByTransactionDateBetweenAndPlanIdIn(@Param("begin") LocalDate begin, @Param("end") LocalDate end, @Param("planIds") List<Integer> planIds);
}
