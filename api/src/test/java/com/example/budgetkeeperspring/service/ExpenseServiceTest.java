package com.example.budgetkeeperspring.service;

import com.example.budgetkeeperspring.dto.CategoryTrendDTO;
import com.example.budgetkeeperspring.dto.DailyExpensesDTO;
import com.example.budgetkeeperspring.dto.TreeMapExpenseDto;
import com.example.budgetkeeperspring.dto.PieChartExpenseDto;
import com.example.budgetkeeperspring.entity.RecurringPlannedExpense;
import com.example.budgetkeeperspring.dto.ExpenseDTO;
import com.example.budgetkeeperspring.dto.MonthCategoryAmountDTO;
import com.example.budgetkeeperspring.dto.PurchaseInfoDTO;
import com.example.budgetkeeperspring.entity.Account;
import com.example.budgetkeeperspring.entity.Category;
import com.example.budgetkeeperspring.entity.Expense;
import com.example.budgetkeeperspring.entity.Plan;
import com.example.budgetkeeperspring.entity.PlannedExpense;
import com.example.budgetkeeperspring.exception.NotFoundException;
import com.example.budgetkeeperspring.mapper.ExpenseMapper;
import com.example.budgetkeeperspring.repository.AccountRepository;
import com.example.budgetkeeperspring.repository.CategoryRepository;
import com.example.budgetkeeperspring.repository.ExpenseRepository;
import com.example.budgetkeeperspring.repository.PlanRepository;
import com.example.budgetkeeperspring.repository.PlannedExpenseRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static com.example.budgetkeeperspring.service.CategoryLevelService.INCOME_CATEGORY_LEVEL;
import static com.example.budgetkeeperspring.service.CategoryLevelService.INVESTMENT_CATEGORY_LEVEL;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ExpenseServiceTest {

    @Mock
    ExpenseRepository expenseRepository;

    @Mock
    AccountRepository accountRepository;

    @Mock
    CategoryRepository categoryRepository;

    @Mock
    GoalService goalService;

    @Mock
    LogService logService;

    @Mock
    PlanRepository planRepository;

    @Mock
    PlannedExpenseRepository plannedExpenseRepository;

    @Mock
    CategoryLevelService categoryLevelService;

    @InjectMocks
    ExpenseService expenseService;

    @Spy
    ExpenseMapper expenseMapper = Mappers.getMapper(ExpenseMapper.class);

    @Test
    void findAll_withoutFilters() {

        Expense a = new Expense();
        a.setAmount(BigDecimal.valueOf(-50));
        a.setCategory(new Category("TestA"));

        Expense b = new Expense();
        b.setCategory(new Category("TestB"));
        b.setAmount(BigDecimal.valueOf(-120));

        when(expenseRepository
                .findAllByOrderByTransactionDateDesc())
                .thenReturn(new ArrayList<>(
                        Arrays.asList(a, b))
                );

        List<ExpenseDTO> result = expenseService.findAll(new HashMap<>());

        assertEquals(2, result.size());
    }


    @Test
    void findAll_withFilters() {

        Category unknownCategory = Category.builder()
                .id(CategoryService.UNKNOWN_CATEGORY)
                .name("Unknown")
                .build();

        Expense a = new Expense();
        a.setAmount(BigDecimal.valueOf(-50));
        a.setCategory(Category.builder().id(1L).name("TestA").build());

        Expense b = new Expense();
        b.setAmount(BigDecimal.valueOf(-120));
        b.setTransactionDate(LocalDate.of(2023, 1, 14));
        b.setTitle("test");
        b.setPayee("test_user");
        b.setCategory(unknownCategory);

        Expense c = new Expense();
        c.setAmount(BigDecimal.valueOf(120));
        c.setCategory(Category.builder().id(2L).name("TestC").build());

        Expense d = new Expense();
        d.setAmount(BigDecimal.valueOf(-120));
        d.setCategory(Category.builder().id(3L).name("TestD").build());

        when(expenseRepository
                .findAllByOrderByTransactionDateDesc())
                .thenReturn(new ArrayList<>(
                        Arrays.asList(a, b, c, d))
                );

        List<ExpenseDTO> result = expenseService.findAll(Map.of(
                "onlyEmptyCategories", true,
                "onlyExpenses", true,
                "dateFrom", "2023-01-01",
                "dateTo", "2023-01-31",
                "description", "test"));

        assertEquals(1, result.size());
    }

    @Test
    void findAll_withCategoryFilter() {

        Expense a = new Expense();
        a.setAmount(BigDecimal.valueOf(-50));
        a.setCategory(new Category("TestA"));

        Expense b = new Expense();
        b.setAmount(BigDecimal.valueOf(-120));
        b.setTransactionDate(LocalDate.of(2023, 1, 14));
        b.setTitle("test");
        b.setPayee("test_user");

        when(expenseRepository
                .findAllByOrderByTransactionDateDesc())
                .thenReturn(new ArrayList<>(
                        Arrays.asList(a, b))
                );

        List<ExpenseDTO> result = expenseService.findAll(Map.of(
                "onlyEmptyCategories", false,
                "category", "TestA"));

        assertEquals(1, result.size());
    }

    @Test
    void getDailyExpenses() {

        Expense a = new Expense();
        a.setAmount(BigDecimal.valueOf(-50));
        a.setTransactionDate(LocalDate.of(2023, 1, 12));

        Expense b = new Expense();
        b.setTransactionDate(LocalDate.of(2023, 1, 12));
        b.setAmount(BigDecimal.valueOf(-120));

        Expense c = new Expense();
        c.setTransactionDate(LocalDate.of(2023, 1, 13));
        c.setAmount(BigDecimal.valueOf(-20));

        when(expenseRepository
                .findAllByTransactionDateBetweenWithoutLevels(any(), any(), eq(List.of(INVESTMENT_CATEGORY_LEVEL, INCOME_CATEGORY_LEVEL))))
                .thenReturn(new ArrayList<>(
                        Arrays.asList(a, b, c))
                );

        List<DailyExpensesDTO> result = expenseService.getDailyExpenses(null, null);

        assertEquals(2, result.size());
        assertTrue(result.stream().anyMatch(p -> p.getAmount().compareTo(BigDecimal.valueOf(170)) == 0 && p.getDay() == 12));
        assertTrue(result.stream().anyMatch(p -> p.getAmount().compareTo(BigDecimal.valueOf(20)) == 0 && p.getDay() == 13));
        assertEquals(List.of(BigDecimal.valueOf(120), BigDecimal.valueOf(50)),
                result.get(0).getExpenses().stream().map(DailyExpensesDTO.Item::amount).toList());
        assertTrue(result.stream().flatMap(d -> d.getExpenses().stream()).noneMatch(DailyExpensesDTO.Item::automatic));
    }

    @Test
    void getDailyExpenses_carriesCategoryLevelName() {
        Category food = new Category();
        food.setLevel(0);
        Expense groceries = new Expense();
        groceries.setTransactionDate(LocalDate.of(2023, 1, 12));
        groceries.setAmount(BigDecimal.valueOf(-50));
        groceries.setCategory(food);

        Expense uncategorised = new Expense();
        uncategorised.setTransactionDate(LocalDate.of(2023, 1, 12));
        uncategorised.setAmount(BigDecimal.valueOf(-10));

        when(expenseRepository.findAllByTransactionDateBetweenWithoutLevels(any(), any(), any()))
                .thenReturn(List.of(groceries, uncategorised));
        when(categoryLevelService.getCategoryLevels()).thenReturn(Map.of(0, "Podstawa"));

        List<DailyExpensesDTO.Item> items = expenseService.getDailyExpenses(null, null).get(0).getExpenses();

        assertEquals(Arrays.asList("Podstawa", null), items.stream().map(DailyExpensesDTO.Item::level).toList());
    }

    @Test
    void getDailyExpenses_flagsRecurringAndTransfersAsAutomatic() {
        PlannedExpense recurring = new PlannedExpense();
        recurring.setRecurringPayment(new RecurringPlannedExpense());
        Expense bill = new Expense();
        bill.setTransactionDate(LocalDate.of(2023, 1, 12));
        bill.setAmount(BigDecimal.valueOf(-100));
        bill.setPlannedExpense(recurring);

        Expense transfer = new Expense();
        transfer.setTransactionDate(LocalDate.of(2023, 1, 12));
        transfer.setAmount(BigDecimal.valueOf(-200));
        transfer.setDestinationAccount(new Account());

        Expense oneOffPlanned = new Expense();
        oneOffPlanned.setTransactionDate(LocalDate.of(2023, 1, 12));
        oneOffPlanned.setAmount(BigDecimal.valueOf(-30));
        oneOffPlanned.setPlannedExpense(new PlannedExpense());

        when(expenseRepository.findAllByTransactionDateBetweenWithoutLevels(any(), any(), any()))
                .thenReturn(List.of(bill, transfer, oneOffPlanned));

        List<DailyExpensesDTO.Item> items = expenseService.getDailyExpenses(null, null).get(0).getExpenses();

        assertEquals(List.of(true, true, false), items.stream().map(DailyExpensesDTO.Item::automatic).toList());
    }

    @Test
    void getTop10ExpensesForTimePeriod_untitledExpenseFallsBackToPayee() {
        Expense untitled = new Expense();
        untitled.setTransactionDate(LocalDate.of(2023, 1, 12));
        untitled.setAmount(BigDecimal.valueOf(-40));
        untitled.setPayee("Sklep");

        when(expenseRepository.findAllByTransactionDateBetweenWithoutLevels(any(), any(), any()))
                .thenReturn(List.of(untitled));

        List<PieChartExpenseDto> result = expenseService.getTop10ExpensesForTimePeriod(null, null);

        assertEquals("Sklep", result.get(0).getName());
    }

    @Test
    void findAll_withDateFromFilter() {
        Expense a = new Expense();
        a.setAmount(BigDecimal.valueOf(-50));
        a.setTransactionDate(LocalDate.of(2023, 1, 10));
        a.setCategory(new Category("TestA"));

        Expense b = new Expense();
        b.setAmount(BigDecimal.valueOf(-120));
        b.setTransactionDate(LocalDate.of(2023, 1, 20));
        b.setCategory(new Category("TestB"));

        Expense c = new Expense();
        c.setAmount(BigDecimal.valueOf(-80));
        c.setTransactionDate(LocalDate.of(2023, 1, 30));
        c.setCategory(new Category("TestC"));

        when(expenseRepository
                .findAllByOrderByTransactionDateDesc())
                .thenReturn(new ArrayList<>(
                        Arrays.asList(a, b, c))
                );

        List<ExpenseDTO> result = expenseService.findAll(Map.of(
                "dateFrom", "2023-01-20"));

        assertEquals(2, result.size());
    }

    @Test
    void findAll_withDateToFilter() {
        Expense a = new Expense();
        a.setAmount(BigDecimal.valueOf(-50));
        a.setTransactionDate(LocalDate.of(2023, 1, 10));
        a.setCategory(new Category("TestA"));

        Expense b = new Expense();
        b.setAmount(BigDecimal.valueOf(-120));
        b.setTransactionDate(LocalDate.of(2023, 1, 20));
        b.setCategory(new Category("TestB"));

        Expense c = new Expense();
        c.setAmount(BigDecimal.valueOf(-80));
        c.setTransactionDate(LocalDate.of(2023, 1, 30));
        c.setCategory(new Category("TestC"));

        when(expenseRepository
                .findAllByOrderByTransactionDateDesc())
                .thenReturn(new ArrayList<>(
                        Arrays.asList(a, b, c))
                );

        List<ExpenseDTO> result = expenseService.findAll(Map.of(
                "dateTo", "2023-01-20"));

        assertEquals(2, result.size());
    }

    @Test
    void findAll_withDateRangeFilter() {
        Expense a = new Expense();
        a.setAmount(BigDecimal.valueOf(-50));
        a.setTransactionDate(LocalDate.of(2023, 1, 10));
        a.setCategory(new Category("TestA"));

        Expense b = new Expense();
        b.setAmount(BigDecimal.valueOf(-120));
        b.setTransactionDate(LocalDate.of(2023, 1, 20));
        b.setCategory(new Category("TestB"));

        Expense c = new Expense();
        c.setAmount(BigDecimal.valueOf(-80));
        c.setTransactionDate(LocalDate.of(2023, 1, 30));
        c.setCategory(new Category("TestC"));

        when(expenseRepository
                .findAllByOrderByTransactionDateDesc())
                .thenReturn(new ArrayList<>(
                        Arrays.asList(a, b, c))
                );

        List<ExpenseDTO> result = expenseService.findAll(Map.of(
                "dateFrom", "2023-01-15",
                "dateTo", "2023-01-25"));

        assertEquals(1, result.size());
        assertEquals(BigDecimal.valueOf(-120), result.get(0).getAmount());
    }

    @Test
    void findAll_withDescriptionFilter() {
        Expense a = new Expense();
        a.setAmount(BigDecimal.valueOf(-50));
        a.setTitle("grocery shopping");
        a.setCategory(new Category("TestA"));

        Expense b = new Expense();
        b.setAmount(BigDecimal.valueOf(-120));
        b.setPayee("restaurant xyz");
        b.setCategory(new Category("TestB"));

        Expense c = new Expense();
        c.setAmount(BigDecimal.valueOf(-80));
        c.setNote("shopping for clothes");
        c.setCategory(new Category("TestC"));

        Expense d = new Expense();
        d.setAmount(BigDecimal.valueOf(-30));
        d.setTitle("books");
        d.setCategory(new Category("TestD"));

        when(expenseRepository
                .findAllByOrderByTransactionDateDesc())
                .thenReturn(new ArrayList<>(
                        Arrays.asList(a, b, c, d))
                );

        List<ExpenseDTO> result = expenseService.findAll(Map.of(
                "description", "shop"));

        assertEquals(2, result.size());
    }

    @Test
    void getYearAtGlance_usesPlannedExpenseFromMatchingPlan() {
        Category food = new Category("Food");
        food.setUseInYearlyCharts(true);

        Expense januaryExpense = new Expense();
        januaryExpense.setCategory(food);
        januaryExpense.setAmount(BigDecimal.valueOf(120));
        januaryExpense.setTransactionDate(LocalDate.of(2026, 1, 10));

        Plan januaryPlan = new Plan();
        januaryPlan.setId(11);
        januaryPlan.setStartDate(LocalDate.of(2026, 1, 1));
        januaryPlan.setEndDate(LocalDate.of(2026, 1, 31));

        PlannedExpense plannedExpense = new PlannedExpense();
        plannedExpense.setPlan(januaryPlan);
        plannedExpense.setName("Food");
        plannedExpense.setAmount(BigDecimal.valueOf(100));

        when(expenseRepository.findAllByTransactionDateBetween(any(), any())).thenReturn(List.of(januaryExpense));
        when(categoryRepository.findAll()).thenReturn(List.of(food));
        when(planRepository.findAllByStartDateBetween(any(), any())).thenReturn(List.of(januaryPlan));
        when(plannedExpenseRepository.findAllByPlanIdIn(List.of(11))).thenReturn(List.of(plannedExpense));

        List<MonthCategoryAmountDTO> result = expenseService.getYearAtGlance(2026);

        assertEquals(1, result.size());
        MonthCategoryAmountDTO dto = result.get(0);
        assertEquals(1, dto.getMonth());
        assertEquals("Food", dto.getCategory());
        assertEquals(0, BigDecimal.valueOf(120).compareTo(dto.getAmount()));
        assertEquals(0, BigDecimal.valueOf(100).compareTo(dto.getPlannedAmount()));
        assertEquals(1, dto.getTransactionCount());
        verifyNoInteractions(goalService);
    }

    @Test
    void getYearAtGlance_addsMissingRowForPlannedExpenseWithoutTransactions() {
        Category rent = new Category("Rent");
        rent.setUseInYearlyCharts(true);

        Plan februaryPlan = new Plan();
        februaryPlan.setId(12);
        februaryPlan.setStartDate(LocalDate.of(2026, 2, 1));
        februaryPlan.setEndDate(LocalDate.of(2026, 2, 28));

        PlannedExpense rentPlanPartOne = new PlannedExpense();
        rentPlanPartOne.setPlan(februaryPlan);
        rentPlanPartOne.setName("Rent");
        rentPlanPartOne.setAmount(BigDecimal.valueOf(70));

        PlannedExpense rentPlanPartTwo = new PlannedExpense();
        rentPlanPartTwo.setPlan(februaryPlan);
        rentPlanPartTwo.setName("Rent");
        rentPlanPartTwo.setAmount(BigDecimal.valueOf(30));

        when(expenseRepository.findAllByTransactionDateBetween(any(), any())).thenReturn(List.of());
        when(categoryRepository.findAll()).thenReturn(List.of(rent));
        when(planRepository.findAllByStartDateBetween(any(), any())).thenReturn(List.of(februaryPlan));
        when(plannedExpenseRepository.findAllByPlanIdIn(List.of(12))).thenReturn(List.of(rentPlanPartOne, rentPlanPartTwo));

        List<MonthCategoryAmountDTO> result = expenseService.getYearAtGlance(2026);

        assertEquals(1, result.size());
        MonthCategoryAmountDTO dto = result.get(0);
        assertEquals(2, dto.getMonth());
        assertEquals("Rent", dto.getCategory());
        assertEquals(0, BigDecimal.ZERO.compareTo(dto.getAmount()));
        assertEquals(0, BigDecimal.valueOf(100).compareTo(dto.getPlannedAmount()));
        assertEquals(0, dto.getTransactionCount());
    }

    @Test
    void findAll_withAmountFilter() {
        Expense a = new Expense();
        a.setAmount(BigDecimal.valueOf(-50));
        a.setCategory(new Category("TestA"));

        Expense b = new Expense();
        b.setAmount(BigDecimal.valueOf(-120));
        b.setCategory(new Category("TestB"));

        Expense c = new Expense();
        c.setAmount(BigDecimal.valueOf(-120));
        c.setCategory(new Category("TestC"));

        when(expenseRepository
                .findAllByOrderByTransactionDateDesc())
                .thenReturn(new ArrayList<>(
                        Arrays.asList(a, b, c))
                );

        List<ExpenseDTO> result = expenseService.findAll(Map.of(
                "amount", "-120"));

        assertEquals(2, result.size());
    }

    @Test
    void matchPurchaseInfo_updatesNoteOnMatchingExpense() {
        Expense expense = new Expense();
        expense.setAmount(BigDecimal.valueOf(-45.0));
        expense.setTransactionDate(LocalDate.of(2026, 2, 9));
        expense.setCategory(new Category("Test"));

        when(expenseRepository.findAllByAmountAndTransactionDateBetween(
                any(BigDecimal.class), any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(List.of(expense));
        when(expenseRepository.save(any(Expense.class))).thenReturn(expense);

        PurchaseInfoDTO dto = new PurchaseInfoDTO("45.0", "KARMA DLA PTAKÓW 10kg", "9.02.2026, 09:02", "2026-03-31 17:48:36");
        boolean result = expenseService.matchPurchaseInfo(dto);

        assertTrue(result);
        assertEquals("KARMA DLA PTAKÓW 10kg", expense.getNote());
        verify(expenseRepository).save(expense);
    }

    @Test
    void matchPurchaseInfo_skipsNotedExpenses_prefersClosestDate() {
        Expense noted = new Expense();
        noted.setAmount(BigDecimal.valueOf(-45.0));
        noted.setTransactionDate(LocalDate.of(2026, 2, 9));
        noted.setNote("wpisane ręcznie");
        Expense far = new Expense();
        far.setAmount(BigDecimal.valueOf(-45.0));
        far.setTransactionDate(LocalDate.of(2026, 2, 12));
        Expense close = new Expense();
        close.setAmount(BigDecimal.valueOf(-45.0));
        close.setTransactionDate(LocalDate.of(2026, 2, 10));
        when(expenseRepository.findAllByAmountAndTransactionDateBetween(any(), any(), any()))
                .thenReturn(List.of(noted, far, close));

        boolean result = expenseService.matchPurchaseInfo(new PurchaseInfoDTO("45,00", "KARMA", "9.02.2026, 09:02", null));

        assertTrue(result);
        assertEquals("wpisane ręcznie", noted.getNote());
        assertNull(far.getNote());
        assertEquals("KARMA", close.getNote());
        verify(expenseRepository).save(close);
    }

    @Test
    void matchPurchaseInfo_repeatPurchase_notesTheCloserBareExpense() {
        Expense first = new Expense();
        first.setAmount(BigDecimal.valueOf(-45.0));
        first.setTransactionDate(LocalDate.of(2026, 2, 7));
        first.setNote("KARMA");
        Expense second = new Expense();
        second.setAmount(BigDecimal.valueOf(-45.0));
        second.setTransactionDate(LocalDate.of(2026, 2, 9));
        when(expenseRepository.findAllByAmountAndTransactionDateBetween(any(), any(), any()))
                .thenReturn(List.of(first, second));

        assertTrue(expenseService.matchPurchaseInfo(new PurchaseInfoDTO("45,00", "KARMA", "9.02.2026, 09:02", null)));
        assertEquals("KARMA", second.getNote());
        verify(expenseRepository).save(second);
    }

    @Test
    void matchPurchaseInfo_withoutName_acknowledgedWithoutLookup() {
        assertTrue(expenseService.matchPurchaseInfo(new PurchaseInfoDTO("45,00", null, "9.02.2026, 09:02", null)));
        verify(expenseRepository, never()).findAllByAmountAndTransactionDateBetween(any(), any(), any());
        verify(logService).expense(isNull(), eq(LogService.WARN), startsWith("purchase_info bez nazwy produktu"));
    }

    @Test
    void matchPurchaseInfo_alreadyNoted_isMatchedWithoutSaving() {
        Expense done = new Expense();
        done.setAmount(BigDecimal.valueOf(-45.0));
        done.setTransactionDate(LocalDate.of(2026, 2, 9));
        done.setNote("KARMA");
        when(expenseRepository.findAllByAmountAndTransactionDateBetween(any(), any(), any()))
                .thenReturn(List.of(done));

        assertTrue(expenseService.matchPurchaseInfo(new PurchaseInfoDTO("45,00", "KARMA", "9.02.2026, 09:02", null)));
        verify(expenseRepository, never()).save(any());
    }

    @Test
    void matchPurchaseInfo_onlyNotedCandidates_returnsFalse() {
        Expense noted = new Expense();
        noted.setAmount(BigDecimal.valueOf(-45.0));
        noted.setTransactionDate(LocalDate.of(2026, 2, 9));
        noted.setNote("coś innego");
        when(expenseRepository.findAllByAmountAndTransactionDateBetween(any(), any(), any()))
                .thenReturn(List.of(noted));

        assertFalse(expenseService.matchPurchaseInfo(new PurchaseInfoDTO("45,00", "KARMA", "9.02.2026, 09:02", null)));
        assertEquals("coś innego", noted.getNote());
        verify(expenseRepository, never()).save(any());
    }

    @Test
    void getExpensesForTimePeriod_skipsWithdrawalsAndRefunds() {
        Category investments = new Category("inwestycje");
        investments.setLevel(INVESTMENT_CATEGORY_LEVEL);
        Expense deposit = new Expense();
        deposit.setTitle("Przelew");
        deposit.setAmount(BigDecimal.valueOf(-100));
        deposit.setCategory(investments);
        Expense withdrawal = new Expense();
        withdrawal.setTitle("Między Twoimi kontami");
        withdrawal.setAmount(BigDecimal.valueOf(40));
        withdrawal.setCategory(investments);
        Category fund = new Category("fundusz awaryjny");
        fund.setLevel(INVESTMENT_CATEGORY_LEVEL);
        Expense fundIn = new Expense();
        fundIn.setTitle("Między Twoimi kontami");
        fundIn.setAmount(BigDecimal.valueOf(-10));
        fundIn.setCategory(fund);
        Expense fundOut = new Expense();
        fundOut.setTitle("Między Twoimi kontami");
        fundOut.setAmount(BigDecimal.valueOf(10));
        fundOut.setCategory(fund);
        when(expenseRepository.findAllByTransactionDateBetweenWithoutLevels(any(), any(), any()))
                .thenReturn(List.of(deposit, withdrawal, fundIn, fundOut));
        when(categoryLevelService.getCategoryLevels()).thenReturn(Map.of(INVESTMENT_CATEGORY_LEVEL, "Inwestycje"));

        List<TreeMapExpenseDto> result = expenseService.getExpensesForTimePeriod(null, null);

        // withdrawal left out (not added as abs), fund netting to 0 dropped entirely
        assertEquals(1, result.size());
        List<TreeMapExpenseDto> categories = result.get(0).getChildren();
        assertEquals(List.of("inwestycje"), categories.stream().map(TreeMapExpenseDto::getName).toList());
        assertEquals(List.of(new BigDecimal("100.00")), categories.get(0).getChildren().stream().map(TreeMapExpenseDto::getAmount).toList());
    }

    @Test
    void matchPurchaseInfo_returnsFalseWhenNoMatchFound() {
        when(expenseRepository.findAllByAmountAndTransactionDateBetween(
                any(BigDecimal.class), any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(Collections.emptyList());

        PurchaseInfoDTO dto = new PurchaseInfoDTO("45.0", "KARMA DLA PTAKÓW 10kg", "9.02.2026, 09:02", "2026-03-31 17:48:36");
        boolean result = expenseService.matchPurchaseInfo(dto);

        assertFalse(result);
        verify(expenseRepository, never()).save(any());
    }

    @Test
    void getLivingExpensesComparison_groupsByYearAndMonth() {
        Category biedronka = new Category("Biedronka");
        Category rachunki = new Category("Rachunki");

        Expense e1 = new Expense();
        e1.setCategory(biedronka);
        e1.setAmount(BigDecimal.valueOf(-200));
        e1.setTransactionDate(LocalDate.of(2023, 3, 5));

        Expense e2 = new Expense();
        e2.setCategory(rachunki);
        e2.setAmount(BigDecimal.valueOf(-150));
        e2.setTransactionDate(LocalDate.of(2023, 3, 15));

        Expense e3 = new Expense();
        e3.setCategory(biedronka);
        e3.setAmount(BigDecimal.valueOf(-300));
        e3.setTransactionDate(LocalDate.of(2024, 3, 10));

        when(expenseRepository.findAllByCategoryNameIn(List.of("Biedronka", "Rachunki")))
                .thenReturn(List.of(e1, e2, e3));

        Map<Integer, List<MonthCategoryAmountDTO>> result =
                expenseService.getLivingExpensesComparison(List.of("Biedronka", "Rachunki"));

        assertEquals(2, result.size());

        List<MonthCategoryAmountDTO> month2023 = result.get(2023);
        assertNotNull(month2023);
        assertEquals(1, month2023.size());
        assertEquals(3, month2023.get(0).getMonth());
        assertEquals(0, month2023.get(0).getAmount().compareTo(BigDecimal.valueOf(350)));

        List<MonthCategoryAmountDTO> month2024 = result.get(2024);
        assertNotNull(month2024);
        assertEquals(1, month2024.size());
        assertEquals(0, month2024.get(0).getAmount().compareTo(BigDecimal.valueOf(300)));
    }

    @Test
    void getLivingExpensesComparison_emptyCategories_returnsEmptyMap() {
        Map<Integer, List<MonthCategoryAmountDTO>> result =
                expenseService.getLivingExpensesComparison(Collections.emptyList());

        assertTrue(result.isEmpty());
        verify(expenseRepository, never()).findAllByCategoryNameIn(any());
    }

    @Test
    void getLivingExpensesComparison_ignoresPositiveAmounts() {
        Category cat = new Category("Biedronka");

        Expense expense = new Expense();
        expense.setCategory(cat);
        expense.setAmount(BigDecimal.valueOf(-100));
        expense.setTransactionDate(LocalDate.of(2024, 1, 10));

        Expense income = new Expense();
        income.setCategory(cat);
        income.setAmount(BigDecimal.valueOf(500));
        income.setTransactionDate(LocalDate.of(2024, 1, 20));

        when(expenseRepository.findAllByCategoryNameIn(List.of("Biedronka")))
                .thenReturn(List.of(expense, income));

        Map<Integer, List<MonthCategoryAmountDTO>> result =
                expenseService.getLivingExpensesComparison(List.of("Biedronka"));

        List<MonthCategoryAmountDTO> months = result.get(2024);
        assertNotNull(months);
        assertEquals(1, months.size());
        assertEquals(0, months.get(0).getAmount().compareTo(BigDecimal.valueOf(100)));
    }

    @Test
    void getLivingExpensesComparison_resultIsOrderedByYear() {
        Category cat = new Category("Biedronka");

        Expense e2024 = new Expense();
        e2024.setCategory(cat);
        e2024.setAmount(BigDecimal.valueOf(-100));
        e2024.setTransactionDate(LocalDate.of(2024, 5, 1));

        Expense e2022 = new Expense();
        e2022.setCategory(cat);
        e2022.setAmount(BigDecimal.valueOf(-200));
        e2022.setTransactionDate(LocalDate.of(2022, 5, 1));

        Expense e2023 = new Expense();
        e2023.setCategory(cat);
        e2023.setAmount(BigDecimal.valueOf(-150));
        e2023.setTransactionDate(LocalDate.of(2023, 5, 1));

        when(expenseRepository.findAllByCategoryNameIn(List.of("Biedronka")))
                .thenReturn(List.of(e2024, e2022, e2023));

        Map<Integer, List<MonthCategoryAmountDTO>> result =
                expenseService.getLivingExpensesComparison(List.of("Biedronka"));

        List<Integer> years = new ArrayList<>(result.keySet());
        assertEquals(List.of(2022, 2023, 2024), years);
    }

    // ─── createExpense tests ────────────────────────────────────────────────────

    @Test
    void createExpense_withCategoryAndPositiveAmount_setsDestinationAccount() {
        Account defaultAccount = Account.builder().id(1L).name("Default").defaultAccount(true).build();
        when(accountRepository.findByDefaultAccountTrue()).thenReturn(defaultAccount);

        Category category = new Category("Salary");
        ExpenseDTO dto = ExpenseDTO.builder().amount(BigDecimal.valueOf(500)).transactionDate("2026-07-19").build();

        Expense savedExpense = new Expense();
        savedExpense.setAmount(BigDecimal.valueOf(500));
        savedExpense.setCategory(category);
        savedExpense.setDestinationAccount(defaultAccount);
        when(expenseRepository.save(any(Expense.class))).thenReturn(savedExpense);

        ExpenseDTO result = expenseService.createExpense(dto, category);

        ArgumentCaptor<Expense> captor = ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).save(captor.capture());
        Expense captured = captor.getValue();

        assertNull(captured.getSourceAccount());
        assertEquals(defaultAccount, captured.getDestinationAccount());
        assertEquals(category, captured.getCategory());
        assertNotNull(result);
    }

    @Test
    void createExpense_withCategoryAndNegativeAmount_setsSourceAccount() {
        Account defaultAccount = Account.builder().id(1L).name("Default").defaultAccount(true).build();
        when(accountRepository.findByDefaultAccountTrue()).thenReturn(defaultAccount);

        Category category = new Category("Food");
        ExpenseDTO dto = ExpenseDTO.builder().amount(BigDecimal.valueOf(-100)).transactionDate("2026-07-19").build();

        Expense savedExpense = new Expense();
        savedExpense.setAmount(BigDecimal.valueOf(-100));
        savedExpense.setCategory(category);
        savedExpense.setSourceAccount(defaultAccount);
        when(expenseRepository.save(any(Expense.class))).thenReturn(savedExpense);

        ExpenseDTO result = expenseService.createExpense(dto, category);

        ArgumentCaptor<Expense> captor = ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).save(captor.capture());
        Expense captured = captor.getValue();

        assertEquals(defaultAccount, captured.getSourceAccount());
        assertNull(captured.getDestinationAccount());
        assertNotNull(result);
    }

    @Test
    void createExpense_withCategoryAndAccounts_savesAndReturnsMappedDto() {
        Category category = new Category("Transport");
        Account source = Account.builder().id(2L).name("Wallet").build();
        Account destination = Account.builder().id(3L).name("Savings").build();
        ExpenseDTO dto = ExpenseDTO.builder()
                .amount(BigDecimal.valueOf(-50))
                .transactionDate("2026-07-19")
                .title("Bus ticket")
                .build();

        Expense savedExpense = new Expense();
        savedExpense.setAmount(BigDecimal.valueOf(-50));
        savedExpense.setTitle("Bus ticket");
        savedExpense.setCategory(category);
        savedExpense.setSourceAccount(source);
        savedExpense.setDestinationAccount(destination);
        when(expenseRepository.save(any(Expense.class))).thenReturn(savedExpense);

        ExpenseDTO result = expenseService.createExpense(dto, category, source, destination);

        ArgumentCaptor<Expense> captor = ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).save(captor.capture());
        Expense captured = captor.getValue();

        assertEquals(category, captured.getCategory());
        assertEquals(source, captured.getSourceAccount());
        assertEquals(destination, captured.getDestinationAccount());
        assertEquals(0, BigDecimal.valueOf(-50).compareTo(result.getAmount()));
    }

    @Test
    void createExpense_assignsMatchingPlannedExpense() {
        Category category = new Category("Utilities");
        category.setId(5L);
        PlannedExpense plannedExpense = new PlannedExpense();
        plannedExpense.setAmount(BigDecimal.valueOf(100));
        Account defaultAccount = Account.builder().id(1L).name("Default").defaultAccount(true).build();
        ExpenseDTO dto = ExpenseDTO.builder()
                .amount(BigDecimal.valueOf(-50))
                .title("Electricity")
                .transactionDate("2026-07-19")
                .build();
        Expense savedExpense = new Expense();
        savedExpense.setAmount(dto.getAmount());

        plannedExpense.setName("Electricity");
        when(plannedExpenseRepository.findAllByPlan_StartDateLessThanEqualAndPlan_EndDateGreaterThanEqualOrderById(
                LocalDate.of(2026, 7, 19), LocalDate.of(2026, 7, 19))).thenReturn(List.of(plannedExpense));
        when(accountRepository.findByDefaultAccountTrue()).thenReturn(defaultAccount);
        when(expenseRepository.save(any(Expense.class))).thenReturn(savedExpense);

        expenseService.createExpenseFromQueue(dto, category);

        ArgumentCaptor<Expense> captor = ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).save(captor.capture());
        Expense persistedExpense = captor.getValue();
        assertTrue(persistedExpense.isAutomaticCategory());
        assertSame(plannedExpense, persistedExpense.getPlannedExpense());
    }

    private static PlannedExpense planned(String name) {
        PlannedExpense p = new PlannedExpense();
        p.setName(name);
        return p;
    }

    private static Expense expense(String title, String categoryName) {
        Expense e = new Expense();
        e.setTitle(title);
        e.setCategory(new Category(categoryName));
        return e;
    }

    @Test
    void matchPlannedExpense_rulesInOrder() {
        PlannedExpense spotify = planned("Spotify P46950D4A0 Stockholm");
        PlannedExpense fundraiser = planned("Schronisko");
        PlannedExpense sport = planned("sport");
        PlannedExpense exact = planned("Joga");
        List<PlannedExpense> plan = List.of(spotify, fundraiser, sport, exact);

        assertSame(spotify, ExpenseService.matchPlannedExpense(expense("Spotify P4A3E3A69D Stockholm", "abonament"), plan).orElseThrow());
        assertSame(fundraiser, ExpenseService.matchPlannedExpense(expense("cel szczegółowy: Schronisko Psie Pole", "darowizny"), plan).orElseThrow());
        assertSame(sport, ExpenseService.matchPlannedExpense(expense("Basen", "sport"), plan).orElseThrow());
        // exact title wins over the category envelope
        assertSame(exact, ExpenseService.matchPlannedExpense(expense("Joga", "sport"), plan).orElseThrow());
        // whole words only: "sport" must not match "transport"
        assertTrue(ExpenseService.matchPlannedExpense(expense("Bilet transport miejski", "bilety"), plan).isEmpty());
        assertTrue(ExpenseService.matchPlannedExpense(expense("ZABKA Z4897 WROCLAW", "osiedlowy"), plan).isEmpty());
        // punctuation next to a word doesn't block the match
        assertSame(spotify, ExpenseService.matchPlannedExpense(expense("SPOTIFY*P123, Stockholm", "abonament"), plan).orElseThrow());
    }

    @Test
    void createExpenseFromQueue_planMatching_onlyExpenses_paidOnExactAbsAmount() {
        Category category = new Category("abonament");
        category.setId(5L);
        PlannedExpense spotify = planned("Spotify Stockholm");
        spotify.setAmount(BigDecimal.valueOf(26.99));
        when(plannedExpenseRepository.findAllByPlan_StartDateLessThanEqualAndPlan_EndDateGreaterThanEqualOrderById(any(), any()))
                .thenReturn(List.of(spotify));
        when(expenseRepository.save(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));
        ArgumentCaptor<Expense> captor = ArgumentCaptor.forClass(Expense.class);

        expenseService.createExpenseFromQueue(ExpenseDTO.builder().amount(BigDecimal.valueOf(26.99))
                .title("Spotify Stockholm zwrot").transactionDate("2026-12-07").build(), category);
        expenseService.createExpenseFromQueue(ExpenseDTO.builder().amount(BigDecimal.valueOf(-26.99))
                .title("Spotify P4A3E3A69D Stockholm").transactionDate("2026-12-07").build(), category);

        verify(expenseRepository, times(2)).save(captor.capture());
        assertNull(captor.getAllValues().get(0).getPlannedExpense());
        assertSame(spotify, captor.getAllValues().get(1).getPlannedExpense());
        assertTrue(spotify.isPaid());
    }

    @Test
    void getTop10ExpensesForTimePeriod_skipsIncome() {
        Expense salary = new Expense();
        salary.setTitle("Wypłata");
        salary.setAmount(BigDecimal.valueOf(5000));
        Expense shop = new Expense();
        shop.setTitle("Sklep");
        shop.setAmount(BigDecimal.valueOf(-40));
        when(expenseRepository.findAllByTransactionDateBetweenWithoutLevels(any(), any(), any()))
                .thenReturn(List.of(salary, shop));

        List<PieChartExpenseDto> result = expenseService.getTop10ExpensesForTimePeriod(null, null);

        assertEquals(List.of("Sklep"), result.stream().map(PieChartExpenseDto::getName).toList());
    }

    @Test
    void createExpense_withNullCategoryId_usesUnknownCategory() {
        ExpenseDTO dto = ExpenseDTO.builder()
                .amount(BigDecimal.valueOf(-30))
                .transactionDate("2026-07-19")
                .categoryId(null)
                .sourceAccountId(1L)
                .destinationAccountId(2L)
                .build();

        Category unknownCategory = Category.builder().id(CategoryService.UNKNOWN_CATEGORY).name("Unknown").build();
        when(categoryRepository.findById(CategoryService.UNKNOWN_CATEGORY)).thenReturn(Optional.of(unknownCategory));

        Account source = Account.builder().id(1L).build();
        Account destination = Account.builder().id(2L).build();
        when(accountRepository.getReferenceById(1L)).thenReturn(source);
        when(accountRepository.getReferenceById(2L)).thenReturn(destination);

        Expense savedExpense = new Expense();
        savedExpense.setAmount(BigDecimal.valueOf(-30));
        savedExpense.setCategory(unknownCategory);
        when(expenseRepository.save(any(Expense.class))).thenReturn(savedExpense);

        ExpenseDTO result = expenseService.createExpense(dto);

        assertEquals(CategoryService.UNKNOWN_CATEGORY, dto.getCategoryId());
        verify(categoryRepository).findById(CategoryService.UNKNOWN_CATEGORY);
        assertNotNull(result);
    }

    @Test
    void createExpense_withValidCategoryId_loadsCategoryById() {
        long categoryId = 10L;
        ExpenseDTO dto = ExpenseDTO.builder()
                .amount(BigDecimal.valueOf(-80))
                .transactionDate("2026-07-19")
                .categoryId(categoryId)
                .sourceAccountId(1L)
                .destinationAccountId(2L)
                .build();

        Category category = Category.builder().id(categoryId).name("Groceries").build();
        when(categoryRepository.findById(categoryId)).thenReturn(Optional.of(category));

        Account source = Account.builder().id(1L).build();
        Account destination = Account.builder().id(2L).build();
        when(accountRepository.getReferenceById(1L)).thenReturn(source);
        when(accountRepository.getReferenceById(2L)).thenReturn(destination);

        Expense savedExpense = new Expense();
        savedExpense.setAmount(BigDecimal.valueOf(-80));
        savedExpense.setCategory(category);
        when(expenseRepository.save(any(Expense.class))).thenReturn(savedExpense);

        expenseService.createExpense(dto);

        verify(categoryRepository).findById(categoryId);
        ArgumentCaptor<Expense> captor = ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).save(captor.capture());
        assertEquals(category, captor.getValue().getCategory());
    }

    // ---- getSinkingFundsExpenses ----

    @Test
    void getSinkingFundsExpenses_returnsExpensesForAccount() {
        Account sinkingAccount = Account.builder().id(10L).name("Wakacje").build();

        Expense e1 = new Expense();
        e1.setAmount(BigDecimal.valueOf(-200));
        e1.setCategory(new Category("TestA"));

        Expense e2 = new Expense();
        e2.setAmount(BigDecimal.valueOf(-100));
        e2.setCategory(new Category("TestA"));

        when(accountRepository.findByName("Wakacje")).thenReturn(sinkingAccount);
        when(expenseRepository.findAllByAccount(sinkingAccount)).thenReturn(List.of(e1, e2));

        List<ExpenseDTO> result = expenseService.getSinkingFundsExpenses("Wakacje");

        assertEquals(2, result.size());
        verify(accountRepository).findByName("Wakacje");
        verify(expenseRepository).findAllByAccount(sinkingAccount);
    }

    @Test
    void getSinkingFundsExpenses_returnsEmptyListWhenNoExpenses() {
        Account sinkingAccount = Account.builder().id(11L).name("Remont").build();

        when(accountRepository.findByName("Remont")).thenReturn(sinkingAccount);
        when(expenseRepository.findAllByAccount(sinkingAccount)).thenReturn(Collections.emptyList());

        List<ExpenseDTO> result = expenseService.getSinkingFundsExpenses("Remont");

        assertTrue(result.isEmpty());
    }

    // ---- sinkingFundAccount (via createExpense with Category) ----

    @Test
    void createExpense_withCategory_matchesSinkingFundAccountByAccountNumber() {
        String accountNumber = "12345678901234567890123456";
        Account sinkingAccount = Account.builder().id(20L).name("Auto").accountNumber(accountNumber).sinkingFund(true).build();
        Account defaultAccount = Account.builder().id(1L).name("Główne").defaultAccount(true).build();
        Category category = new Category("Transport");

        ExpenseDTO dto = ExpenseDTO.builder()
                .amount(BigDecimal.valueOf(-500))
                .payee("Przelew na " + accountNumber + " rata")
                .build();

        when(accountRepository.findByDefaultAccountTrue()).thenReturn(defaultAccount);
        when(accountRepository.findBySinkingFundTrue()).thenReturn(List.of(sinkingAccount));
        when(expenseRepository.save(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));

        expenseService.createExpense(dto, category);

        ArgumentCaptor<Expense> captor = ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).save(captor.capture());
        Expense saved = captor.getValue();

        // kwota ujemna -> source = defaultAccount, destination = sinkingAccount
        assertEquals(defaultAccount, saved.getSourceAccount());
        assertEquals(sinkingAccount, saved.getDestinationAccount());
    }

    @Test
    void createExpense_withCategory_positiveAmount_matchesSinkingFundAsSource() {
        String accountNumber = "12345678901234567890123456";
        Account sinkingAccount = Account.builder().id(20L).name("Auto").accountNumber(accountNumber).sinkingFund(true).build();
        Account defaultAccount = Account.builder().id(1L).name("Główne").defaultAccount(true).build();
        Category category = new Category("Zwrot");

        ExpenseDTO dto = ExpenseDTO.builder()
                .amount(BigDecimal.valueOf(300))
                .payee("Zwrot z " + accountNumber)
                .build();

        when(accountRepository.findByDefaultAccountTrue()).thenReturn(defaultAccount);
        when(accountRepository.findBySinkingFundTrue()).thenReturn(List.of(sinkingAccount));
        when(expenseRepository.save(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));

        expenseService.createExpense(dto, category);

        ArgumentCaptor<Expense> captor = ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).save(captor.capture());
        Expense saved = captor.getValue();

        // kwota dodatnia -> source = sinkingAccount, destination = defaultAccount
        assertEquals(sinkingAccount, saved.getSourceAccount());
        assertEquals(defaultAccount, saved.getDestinationAccount());
    }

    @Test
    void createExpenseFromQueue_spacedAccountNumberInTitle_goesToSinkingFund() {
        Account sinkingAccount = Account.builder().id(20L).name("Wakacje").accountNumber("41109019680000000167375433").sinkingFund(true).build();
        Account defaultAccount = Account.builder().id(1L).name("Główne").defaultAccount(true).build();
        Category category = new Category("Cel");
        category.setId(10L);

        ExpenseDTO dto = ExpenseDTO.builder()
                .amount(BigDecimal.valueOf(-200))
                .title("Wpłata automatyczna na cel 41 1090 1968 0000 0001 6737 5433")
                .payee("Odbiorca:PAULINA KACZMAREK")
                .transactionDate("2026-11-01")
                .build();

        when(accountRepository.findByDefaultAccountTrue()).thenReturn(defaultAccount);
        when(accountRepository.findBySinkingFundTrue()).thenReturn(List.of(sinkingAccount));
        when(expenseRepository.save(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));

        expenseService.createExpenseFromQueue(dto, category);

        ArgumentCaptor<Expense> captor = ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).save(captor.capture());
        assertEquals(defaultAccount, captor.getValue().getSourceAccount());
        assertEquals(sinkingAccount, captor.getValue().getDestinationAccount());
    }

    @Test
    void createExpenseFromQueue_titleWithExternalAccountName_goesToThatAccount() {
        Account revolut = Account.builder().id(4L).name("Revolut").build();
        Account defaultAccount = Account.builder().id(5L).name("Główne").defaultAccount(true).build();
        Category category = new Category("Revolut");
        category.setId(10L);

        ExpenseDTO dto = ExpenseDTO.builder()
                .amount(BigDecimal.valueOf(-70))
                .title("REVOLUT**0059* Dublin")
                .transactionDate("2026-07-18")
                .build();

        when(accountRepository.findByDefaultAccountTrue()).thenReturn(defaultAccount);
        when(accountRepository.findBySinkingFundFalseAndDefaultAccountFalse()).thenReturn(List.of(revolut));
        when(expenseRepository.save(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));

        expenseService.createExpenseFromQueue(dto, category);

        ArgumentCaptor<Expense> captor = ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).save(captor.capture());
        assertEquals(defaultAccount, captor.getValue().getSourceAccount());
        assertEquals(revolut, captor.getValue().getDestinationAccount());
    }

    @Test
    void createExpense_withCategory_noMatchingAccountNumber_usesNull() {
        Account defaultAccount = Account.builder().id(1L).name("Główne").defaultAccount(true).build();
        Category category = new Category("Jedzenie");

        ExpenseDTO dto = ExpenseDTO.builder()
                .amount(BigDecimal.valueOf(-50))
                .title("Biedronka zakupy")
                .build();

        when(accountRepository.findByDefaultAccountTrue()).thenReturn(defaultAccount);
        when(expenseRepository.save(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));

        expenseService.createExpense(dto, category);

        ArgumentCaptor<Expense> captor = ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).save(captor.capture());
        Expense saved = captor.getValue();

        // brak dopasowania -> destination = null
        assertEquals(defaultAccount, saved.getSourceAccount());
        assertNull(saved.getDestinationAccount());
    }

    @Test
    void createExpense_withUnknownCategoryId_throwsNotFoundException() {
        long missingCategoryId = 999L;
        ExpenseDTO dto = ExpenseDTO.builder()
                .amount(BigDecimal.valueOf(-20))
                .categoryId(missingCategoryId)
                .sourceAccountId(1L)
                .destinationAccountId(2L)
                .build();

        when(categoryRepository.findById(missingCategoryId)).thenReturn(Optional.empty());

        assertThrows(NotFoundException.class, () -> expenseService.createExpense(dto));
        verify(expenseRepository, never()).save(any());
    }

    @Test
    void getCategoryTrends_comparesLast12MonthsWithPrevious12() {
        // today 2026-10-16 -> last 12 = 2025-10..2026-09, previous 12 = 2024-10..2025-09
        when(expenseRepository.sumNegativeAmountByCategoryAndMonth(any())).thenReturn(List.of(
                new Object[]{"Jedzenie", 1, 2023, 5, BigDecimal.valueOf(-1000)},
                new Object[]{"Jedzenie", 1, 2025, 3, BigDecimal.valueOf(-1000)},
                new Object[]{"Jedzenie", 1, 2025, 9, BigDecimal.valueOf(-500)},
                new Object[]{"Jedzenie", 1, 2025, 10, BigDecimal.valueOf(-2000)},
                new Object[]{"Jedzenie", 1, 2026, 10, BigDecimal.valueOf(-9999)},
                new Object[]{"Kino", 0, 2026, 1, BigDecimal.valueOf(-100)}
        ));

        List<CategoryTrendDTO> result = expenseService.getCategoryTrends(LocalDate.of(2026, 10, 16));

        assertEquals(2, result.size());
        CategoryTrendDTO food = result.get(0);
        assertEquals("Jedzenie", food.getCategory());
        assertEquals(0, food.getLast12().compareTo(BigDecimal.valueOf(2000)));
        assertEquals(0, food.getPrevious12().compareTo(BigDecimal.valueOf(1500)));
        assertEquals(0, food.getDiff().compareTo(BigDecimal.valueOf(500)));
        assertEquals(1.0 / 3, food.getDiffPercent(), 1e-9);
        assertEquals(0, food.getYearly().get(2025).compareTo(BigDecimal.valueOf(3500)));
        // CAGR over full years only: 2023 = 1000, 2025 = 3500
        assertEquals(Math.sqrt(3.5) - 1, food.getCagr(), 1e-9);

        CategoryTrendDTO cinema = result.get(1);
        assertEquals(0, cinema.getDiff().compareTo(BigDecimal.valueOf(100)));
        assertNull(cinema.getDiffPercent());
        assertNull(cinema.getCagr());
    }

    @Test
    void updateExpense_noCategoryMeansUnknown() {
        Expense expense = new Expense();
        expense.setCategory(new Category("Jedzenie"));
        Category unknown = new Category("Nieznana");
        when(expenseRepository.findById(1L)).thenReturn(Optional.of(expense));
        when(categoryRepository.findById(CategoryService.UNKNOWN_CATEGORY)).thenReturn(Optional.of(unknown));
        ExpenseDTO dto = new ExpenseDTO();
        dto.setCategoryId(-1L);

        expenseService.updateExpense(1L, dto);

        assertSame(unknown, expense.getCategory());
        verify(logService).expense(1L, LogService.USER, "kategoria ręcznie: Jedzenie → Nieznana");
    }
}
