package com.example.budgetkeeperspring.repository;

import com.example.budgetkeeperspring.entity.Expense;
import com.example.budgetkeeperspring.entity.Category;
import com.example.budgetkeeperspring.repository.CategoryRepository;
import jakarta.validation.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;


@DataJpaTest
class ExpenseRepositoryTest {

    @Autowired
    ExpenseRepository repository;

    @Autowired
    CategoryRepository categoryRepository;

    @Test
    void save_tooLongName_test() {

        assertThrows(ConstraintViolationException.class, () -> {
            Expense expense = repository.save(Expense.builder()
                    .amount(BigDecimal.TEN)
                    .title("test tdfjlasjdfkdsjkfjdsklfjkadsjfkdsjfkdsjfksdjkfdsklfkldsjfkdsjfkjakfjdksjfkdsjfklaskldjskfjdkslfjkldsjfkldsjfkdsjkfjdsklfjklajfdsjfasfitletdfjlasjdfkdsjkfjdsklfjkadsjfkdsjfkdsjfksdjkfdsklfkldsjfkdsjfkjakfjdksjfkdsjfklaskldjskfjdkslfjkldsjfkldsjfkdsjkfjdsklfjklajfdsjfasfitle")
                    .transactionDate(LocalDate.now())
                    .build());
            repository.flush();
        });
    }

    @Test
    void save_test() {
        Expense expense = repository.save(Expense.builder()
                .amount(BigDecimal.TEN)
                .title("test title")
                .transactionDate(LocalDate.now())
                .build());

        assertThat(expense.getId()).isNotNull();
    }

    @Test
    void retrieveAll_ShouldReturnOnlyUndeletedEntities() {

        repository.save(Expense.builder()
                .amount(BigDecimal.valueOf(-1.99))
                .transactionDate(LocalDate.of(2020, 12, 1))
                .deleted(true)
                .build());

        repository.save(Expense.builder()
                .amount(BigDecimal.valueOf(-1.99))
                .transactionDate(LocalDate.of(2020, 12, 1))
                .build());

        List<Expense> all = repository.findAllByOrderByTransactionDateDesc();
        assertEquals(1, all.size());
        assertTrue(all.stream().noneMatch(Expense::isDeleted));
    }

    @Test
    void findAllByTransactionDateBetweenWithoutLevels_keepsUncategorised() {
        Category salary = new Category("Wypłata");
        salary.setLevel(99);
        salary = categoryRepository.save(salary);
        Category food = categoryRepository.save(new Category("Jedzenie"));

        LocalDate day = LocalDate.of(2024, 1, 10);
        repository.save(Expense.builder().amount(BigDecimal.valueOf(-10)).transactionDate(day).build());
        repository.save(Expense.builder().amount(BigDecimal.valueOf(-20)).transactionDate(day).category(food).build());
        repository.save(Expense.builder().amount(BigDecimal.valueOf(-30)).transactionDate(day).category(salary).build());

        List<Expense> result = repository.findAllByTransactionDateBetweenWithoutLevels(day, day, List.of(99));

        assertThat(result).extracting(e -> e.getAmount().intValue()).containsExactlyInAnyOrder(-10, -20);
    }

    @Test
    void findAllByCategoryNameIn_returnsMatchingExpenses() {
        Category biedronka = categoryRepository.save(new Category("Biedronka"));
        Category rachunki = categoryRepository.save(new Category("Rachunki"));
        Category inne = categoryRepository.save(new Category("Inne"));

        repository.save(Expense.builder().amount(BigDecimal.valueOf(-120)).transactionDate(LocalDate.of(2024, 1, 10)).category(biedronka).build());
        repository.save(Expense.builder().amount(BigDecimal.valueOf(-80)).transactionDate(LocalDate.of(2024, 2, 5)).category(rachunki).build());
        repository.save(Expense.builder().amount(BigDecimal.valueOf(-50)).transactionDate(LocalDate.of(2024, 3, 1)).category(inne).build());

        List<Expense> result = repository.findAllByCategoryNameIn(List.of("Biedronka", "Rachunki"));

        assertThat(result).hasSize(2);
        assertThat(result).allMatch(e -> List.of("Biedronka", "Rachunki").contains(e.getCategory().getName()));
    }

    @Test
    void findAllByCategoryNameIn_emptyList_returnsNoExpenses() {
        Category cat = categoryRepository.save(new Category("Biedronka"));
        repository.save(Expense.builder().amount(BigDecimal.valueOf(-100)).transactionDate(LocalDate.now()).category(cat).build());

        List<Expense> result = repository.findAllByCategoryNameIn(List.of());

        assertThat(result).isEmpty();
    }

    @Test
    void sumNegativeAmountByCategoryAndMonth_groupsAndSkipsExcludedLevels() {
        Category food = new Category("Jedzenie");
        food.setLevel(1);
        food = categoryRepository.save(food);
        Category stocks = new Category("Akcje");
        stocks.setLevel(2);
        stocks = categoryRepository.save(stocks);

        repository.save(Expense.builder().amount(BigDecimal.valueOf(-10)).category(food).transactionDate(LocalDate.of(2025, 3, 1)).build());
        repository.save(Expense.builder().amount(BigDecimal.valueOf(-15)).category(food).transactionDate(LocalDate.of(2025, 3, 20)).build());
        repository.save(Expense.builder().amount(BigDecimal.valueOf(40)).category(food).transactionDate(LocalDate.of(2025, 3, 21)).build());
        repository.save(Expense.builder().amount(BigDecimal.valueOf(-99)).category(stocks).transactionDate(LocalDate.of(2025, 3, 2)).build());

        List<Object[]> result = repository.sumNegativeAmountByCategoryAndMonth(List.of(2));

        assertEquals(1, result.size());
        Object[] row = result.get(0);
        assertEquals("Jedzenie", row[0]);
        assertEquals(1, ((Number) row[1]).intValue());
        assertEquals(2025, ((Number) row[2]).intValue());
        assertEquals(3, ((Number) row[3]).intValue());
        assertEquals(0, ((BigDecimal) row[4]).compareTo(BigDecimal.valueOf(-25)));
    }
}
