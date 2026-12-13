package com.example.budgetkeeperspring.service;

import com.example.budgetkeeperspring.dto.*;
import com.example.budgetkeeperspring.entity.*;
import com.example.budgetkeeperspring.exception.NotFoundException;
import com.example.budgetkeeperspring.mapper.ExpenseMapper;
import com.example.budgetkeeperspring.repository.*;
import com.example.budgetkeeperspring.utils.DateUtils;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import java.util.stream.Collector;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.example.budgetkeeperspring.service.CategoryLevelService.INCOME_CATEGORY_LEVEL;
import static com.example.budgetkeeperspring.service.CategoryLevelService.INVESTMENT_CATEGORY_LEVEL;
import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.reducing;
import static java.util.stream.Collectors.toList;

@Slf4j
@RequiredArgsConstructor
@Service
public class ExpenseService {

    private static final String CATEGORY = "category";
    private static final String SUM_CATEGORY = "SUMA";
    private static final Integer SUM_MONTH = 99;

    private final ExpenseRepository expenseRepository;
    private final CategoryRepository categoryRepository;
    private final AccountRepository accountRepository;
    private final ExpenseMapper expenseMapper;
    private final GoalService goalService;
    private final CategoryLevelService categoryLevelService;
    private final BeneficiaryRepository beneficiaryRepository;
    private final PlanRepository planRepository;
    private final PlannedExpenseRepository plannedExpenseRepository;
    private final LogService logService;

    public ExpenseDTO createExpense(ExpenseDTO expenseDTO, Category category) {
        Account defaultAccount = accountRepository.findByDefaultAccountTrue();
        Account account = counterpartAccount(expenseDTO);
        if (expenseDTO.getAmount().compareTo(BigDecimal.ZERO) > 0) {
            return createExpense(expenseDTO, category, account, defaultAccount);
        }
        return createExpense(expenseDTO, category, defaultAccount, account);
    }

    @Transactional // keeps the matched PlannedExpense managed, so its paid flag is saved
    public ExpenseDTO createExpenseFromQueue(ExpenseDTO expenseDTO, Category category) {
        Account defaultAccount = accountRepository.findByDefaultAccountTrue();
        Account account = counterpartAccount(expenseDTO);
        boolean automaticCategory = CategoryService.UNKNOWN_CATEGORY != category.getId();
        if (expenseDTO.getAmount().compareTo(BigDecimal.ZERO) > 0) {
            return createExpense(expenseDTO, category, account, defaultAccount, true, automaticCategory);
        }
        return createExpense(expenseDTO, category, defaultAccount, account, true, automaticCategory);
    }

    /**
     * Account on the other side of the main account: a sinking fund whose number is in the title or
     * payee (the bank writes it in groups, "41 1090 1968 ...", so spaces are ignored), or an external
     * account (e.g. Revolut top-up) whose name is in the title.
     */
    @Nullable
    private Account counterpartAccount(ExpenseDTO expenseDTO) {
        if (expenseDTO == null) {
            return null;
        }
        String digits = (Objects.toString(expenseDTO.getTitle(), "") + Objects.toString(expenseDTO.getPayee(), ""))
                .replaceAll("\\s", "");
        Optional<Account> sinkingFund = accountRepository.findBySinkingFundTrue()
                .stream()
                .filter(a -> a.getAccountNumber() != null && !a.getAccountNumber().isBlank()
                        && digits.contains(a.getAccountNumber().replaceAll("\\s", "")))
                .findFirst();
        if (sinkingFund.isPresent()) {
            return sinkingFund.get();
        }
        if (expenseDTO.getTitle() == null) {
            return null;
        }
        String title = expenseDTO.getTitle().toLowerCase();
        return accountRepository.findBySinkingFundFalseAndDefaultAccountFalse()
                .stream()
                .filter(a -> a.getName() != null && title.contains(a.getName().toLowerCase()))
                .findFirst()
                .orElse(null);
    }

    public ExpenseDTO createExpense(ExpenseDTO expenseDTO, Category category, Account sourceAccount, Account destinationAccount) {
        return createExpense(expenseDTO, category, sourceAccount, destinationAccount, false, false);
    }

    private ExpenseDTO createExpense(ExpenseDTO expenseDTO, Category category, Account sourceAccount, Account destinationAccount,
                                     boolean matchPlannedExpense, boolean automaticCategory) {
        Expense expense = expenseMapper.mapToEntity(expenseDTO);
        expense.setCategory(category);
        expense.setSourceAccount(sourceAccount);
        expense.setDestinationAccount(destinationAccount);
        expense.setBeneficiary(null);
        expense.setAutomaticCategory(automaticCategory);
        // only expenses go onto a plan, as in PlanService.validateExpenseForPlan
        if (matchPlannedExpense && expense.getAmount().signum() < 0) {
            matchPlannedExpense(expense, plannedExpenseRepository.findAllByPlan_StartDateLessThanEqualAndPlan_EndDateGreaterThanEqualOrderById(
                            expense.getTransactionDate(), expense.getTransactionDate()))
                    .ifPresent(p -> {
                        expense.setPlannedExpense(p);
                        // same rule as manual assignment: paid once assigned expenses cover the planned amount
                        p.setPaid(p.isPaid() || PlanService.isCovered(p, Stream.concat(p.getExpenses().stream(), Stream.of(expense))));
                    });
        }
        return expenseMapper.mapToDto(expenseRepository.save(expense));
    }

    /**
     * Create expense resolving category according to expenseDTO.categoryId:
     * - null: CategoryService.UNKNOWN_CATEGORY
     * - >0: load category by id or throw NotFoundException
     */
    public ExpenseDTO createExpense(ExpenseDTO expenseDTO) {
        Category category;
        if (expenseDTO.getCategoryId() == null) {
            expenseDTO.setCategoryId(CategoryService.UNKNOWN_CATEGORY);
        }
        category = categoryRepository.findById(expenseDTO.getCategoryId()).orElseThrow(NotFoundException::new);

        Account sourceAccount = resolveAccount(expenseDTO.getSourceAccountId());
        Account destinationAccount = resolveAccount(expenseDTO.getDestinationAccountId());
        return createExpense(expenseDTO, category, sourceAccount, destinationAccount);
    }

    public Optional<ExpenseDTO> updateExpense(Long id, ExpenseDTO updateExpenseDTO) {
        AtomicReference<Optional<ExpenseDTO>> expense = new AtomicReference<>();

        expenseRepository.findById(id).ifPresentOrElse(foundExpense -> {
            String oldCategory = foundExpense.getCategoryName();
            foundExpense.setAmount(updateExpenseDTO.getAmount());
            foundExpense.setSourceAccount(resolveAccount(updateExpenseDTO.getSourceAccountId()));
            foundExpense.setDestinationAccount(resolveAccount(updateExpenseDTO.getDestinationAccountId()));
            foundExpense.setBeneficiary(resolveBeneficiary(updateExpenseDTO.getBeneficiaryId()));
            if (updateExpenseDTO.getNote() != null && !updateExpenseDTO.getNote().isBlank()) {
                foundExpense.setNote(updateExpenseDTO.getNote());
            }
            // -1 = "no category" from the GUI: expenses always keep a category, so it means UNKNOWN
            Long categoryId = updateExpenseDTO.getCategoryId() == -1 ? CategoryService.UNKNOWN_CATEGORY : updateExpenseDTO.getCategoryId();
            foundExpense.setCategory(categoryRepository.findById(categoryId).orElseThrow(NotFoundException::new));
            expenseRepository.save(foundExpense);
            if (!oldCategory.equals(foundExpense.getCategoryName())) {
                logService.expense(id, LogService.USER, "kategoria ręcznie: %s → %s".formatted(oldCategory, foundExpense.getCategoryName()));
            }
            expense.set(Optional.of(expenseMapper.mapToDto(foundExpense)));
        }, () -> expense.set(Optional.empty()));

        return expense.get();
    }

    @Transactional
    public void splitExpense(Long id, List<ExpenseDTO> updateExpensesDTOs) {
        List<Expense> updateExpenses = updateExpensesDTOs.stream().map(expenseMapper::mapToEntity).toList();
        updateExpenses.forEach(expense -> {
            Category category = expense.getCategory();
            if (category != null) {
                Category savedCategory = categoryRepository.findById(category.getId()).orElseThrow(NotFoundException::new);
                expense.setCategory(savedCategory);
            }
            expense.setSourceAccount(resolveAccount(expense.getSourceAccount().getId()));
            expense.setDestinationAccount(resolveAccount(expense.getDestinationAccount().getId()));
            expense.setBeneficiary(resolveBeneficiary(expense.getBeneficiary().getId()));

        });
        List<Expense> saved = expenseRepository.saveAll(updateExpenses);
        expenseRepository.deleteById(id);
        logService.expense(id, LogService.USER, "rozdzielono na: " + saved.stream().map(e -> "#" + e.getId()).toList());
        saved.forEach(e -> logService.expense(e.getId(), LogService.USER, "powstał z rozdzielenia #" + id));
    }

    /**
     * First plan item matching the expense, rules in order: exact title; title contains the item name (whole words) once
     * transaction ids (tokens with digits) are dropped from both; item name equals the category name (envelopes).
     */
    static Optional<PlannedExpense> matchPlannedExpense(Expense expense, List<PlannedExpense> candidates) {
        String title = Objects.toString(expense.getTitle(), "");
        String normalizedTitle = " " + withoutIds(title) + " ";
        String categoryName = expense.getCategory() == null ? "" : Objects.toString(expense.getCategory().getName(), "");
        List<Predicate<PlannedExpense>> rules = List.of(
                p -> !title.isEmpty() && title.equals(p.getName()),
                p -> !withoutIds(p.getName()).isEmpty() && normalizedTitle.contains(" " + withoutIds(p.getName()) + " "),
                p -> !categoryName.isEmpty() && categoryName.equalsIgnoreCase(p.getName()));
        return rules.stream()
                .flatMap(rule -> candidates.stream().filter(rule).limit(1))
                .findFirst();
    }

    private static String withoutIds(String text) {
        return Arrays.stream(Objects.toString(text, "").toLowerCase(Locale.ROOT).split("[\\s\\p{Punct}\\u00A0]+"))
                .filter(token -> !token.isEmpty() && token.chars().noneMatch(Character::isDigit))
                .collect(Collectors.joining(" "));
    }

    @Transactional
    public List<DailyExpensesDTO> getDailyExpenses(LocalDate begin, LocalDate end) {
        List<Expense> expenses = expenseRepository.findAllByTransactionDateBetweenWithoutLevels(begin, end, List.of(INVESTMENT_CATEGORY_LEVEL, INCOME_CATEGORY_LEVEL));
        Map<Integer, String> levels = categoryLevelService.getCategoryLevels();
        return expenses.stream()
                .filter(e -> e.getAmount().compareTo(BigDecimal.ZERO) < 0)
                .collect(groupingBy(Expense::getTransactionDay, TreeMap::new, toList()))
                .entrySet().stream()
                .map(entry -> {
                    List<DailyExpensesDTO.Item> items = entry.getValue().stream()
                            .map(e -> new DailyExpensesDTO.Item(e.getDisplayName(), e.getAmount().abs(), isAutomatic(e), e.getNote(),
                                    e.getCategory() == null || e.getCategory().getLevel() == null ? null : levels.get(e.getCategory().getLevel())))
                            .sorted(Comparator.comparing(DailyExpensesDTO.Item::amount).reversed())
                            .toList();
                    BigDecimal sum = items.stream().map(DailyExpensesDTO.Item::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
                    return new DailyExpensesDTO(entry.getKey(), sum, items);
                })
                .toList();
    }

    private static boolean isAutomatic(Expense e) {
        return e.getDestinationAccount() != null
                || (e.getPlannedExpense() != null && e.getPlannedExpense().getRecurringPayment() != null);
    }

    public List<ExpenseDTO> findAll(Map<String, Object> filters) {
        List<Predicate<Expense>> allPredicates = new ArrayList<>();

        if (filters.getOrDefault("onlyEmptyCategories", false).equals(true)) {
            allPredicates.add(p -> p.getCategory().getId() == CategoryService.UNKNOWN_CATEGORY);
        }
        if (filters.getOrDefault("onlyExpenses", false).equals(true)) {
            allPredicates.add(p -> p.getAmount().compareTo(BigDecimal.ZERO) < 0);
        }
        if (filters.get("dateFrom") != null && !filters.get("dateFrom").toString().isEmpty()) {
            LocalDate dateFrom = LocalDate.parse(filters.get("dateFrom").toString());
            allPredicates.add(p -> !p.getTransactionDate().isBefore(dateFrom));
        }
        if (filters.get("dateTo") != null && !filters.get("dateTo").toString().isEmpty()) {
            LocalDate dateTo = LocalDate.parse(filters.get("dateTo").toString());
            allPredicates.add(p -> !p.getTransactionDate().isAfter(dateTo));
        }
        if (filters.get(CATEGORY) != null) {
            allPredicates.add(p -> p.getCategoryName().equals(filters.get(CATEGORY).toString()));
        }
        if (filters.get("categoryId") != null && !filters.get("categoryId").toString().isEmpty()) {
            allPredicates.add(p -> p.getCategory().getId().equals(Long.parseLong(filters.get("categoryId").toString())));
        }
        if (!filters.getOrDefault("description", "").equals("")) {
            String searchTerm = filters.get("description").toString().toLowerCase();
            allPredicates.add(p -> {
                boolean matchesTitle = p.getTitle() != null && p.getTitle().toLowerCase().contains(searchTerm);
                boolean matchesPayee = p.getPayee() != null && p.getPayee().toLowerCase().contains(searchTerm);
                boolean matchesNote = p.getNote() != null && p.getNote().toLowerCase().contains(searchTerm);
                return matchesTitle || matchesPayee || matchesNote;
            });
        }
        if (!filters.getOrDefault("amount", "").equals("")) {
            try {
                BigDecimal filterAmount = new BigDecimal(filters.get("amount").toString());
                allPredicates.add(p -> p.getAmount().compareTo(filterAmount) == 0);
            } catch (NumberFormatException e) {
                // If the amount filter is not a valid number, ignore it
            }
        }

        if (allPredicates.isEmpty()) {
            allPredicates.add(p -> true);
        }

        return expenseRepository.findAllByOrderByTransactionDateDesc()
                .stream()
                .filter(allPredicates.stream().reduce(x -> true, Predicate::and))
                .map(expenseMapper::mapToDto)
                .toList();
    }


    public List<MonthCategoryAmountDTO> getYearAtGlance(int year) {
        LocalDate begin = DateUtils.getBeginOfSelectedYear(year);
        LocalDate end = DateUtils.getEndOfSelectedYear(year);

        List<MonthCategoryAmountDTO> groupedExpenses = new ArrayList<>();

        List<Expense> yearlyExpenses = expenseRepository.findAllByTransactionDateBetween(begin, end)
                .stream()
                .filter(p -> p.getCategory() != null && p.getCategory().isUseInYearlyCharts())
                .toList();

        yearlyExpenses.stream()
                .collect(byMonthAndCategory())
                .forEach((month, value) -> value.forEach((category, amount) -> {
                    long transactionCount = yearlyExpenses.stream().filter(y -> y.getCategory().getName().equals(category) && y.getTransactionMonth() == month).count();
                    groupedExpenses.add(new MonthCategoryAmountDTO(month, category, amount, transactionCount));
                }));

        addPlannedExpensesToYearAtGlance(groupedExpenses, begin, end);

        return groupedExpenses;
    }

    private void addPlannedExpensesToYearAtGlance(List<MonthCategoryAmountDTO> groupedExpenses, LocalDate begin, LocalDate end) {
        Set<String> yearlyChartCategories = categoryRepository.findAll().stream()
                .filter(Category::isUseInYearlyCharts)
                .map(Category::getName)
                .collect(java.util.stream.Collectors.toSet());

        List<Integer> planIds = planRepository.findAllByStartDateBetween(begin, end).stream()
                .map(Plan::getId)
                .toList();

        if (planIds.isEmpty()) {
            return;
        }

        plannedExpenseRepository.findAllByPlanIdIn(planIds).stream()
                .filter(plannedExpense -> plannedExpense.getPlan() != null)
                .filter(plannedExpense -> plannedExpense.getName() != null && yearlyChartCategories.contains(plannedExpense.getName()))
                .collect(groupingBy(plannedExpense -> plannedExpense.getPlan().getStartDate().getMonthValue(),
                        groupingBy(PlannedExpense::getName, reducing(BigDecimal.ZERO, PlannedExpense::getAmount, BigDecimal::add))))
                .forEach((month, value) -> value.forEach((category, amount) ->
                        findOrCreateYearAtGlanceExpense(groupedExpenses, month, category).setPlannedAmount(amount)));
    }

    private MonthCategoryAmountDTO findOrCreateYearAtGlanceExpense(List<MonthCategoryAmountDTO> groupedExpenses, Integer month, String category) {
        return groupedExpenses.stream()
                .filter(expense -> expense.getMonth().equals(month) && expense.getCategory().equals(category))
                .findFirst()
                .orElseGet(() -> {
                    MonthCategoryAmountDTO dto = new MonthCategoryAmountDTO(month, category, BigDecimal.ZERO);
                    groupedExpenses.add(dto);
                    return dto;
                });
    }

    public List<MonthCategoryAmountDTO> getGroupedByCategory(LocalDate begin, LocalDate end,
                                                             boolean withInvestments) {
        List<MonthCategoryAmountDTO> list = new ArrayList<>();
        List<Expense> yearlyExpenses;
        if (withInvestments) {
            yearlyExpenses = expenseRepository.findAllByTransactionDateBetween(begin, end);
        } else {
            yearlyExpenses = expenseRepository.findAllByTransactionDateBetweenWithoutLevels(begin, end, List.of(INVESTMENT_CATEGORY_LEVEL));
        }

        yearlyExpenses
                .stream()
                .collect(byMonthAndCategory())
                .forEach((month, value) ->
                        value.forEach((category, amount) -> {
                                    if (amount.compareTo(BigDecimal.ZERO) < 0)
                                        list.add(new MonthCategoryAmountDTO(month, category, amount.abs()));
                                }
                        ));
        return list.stream().sorted(Comparator.comparing(MonthCategoryAmountDTO::getAmount).reversed()).toList();
    }

    public Optional<ExpenseDTO> findById(Long id) {
        return Optional.ofNullable(expenseMapper.mapToDto(expenseRepository.findById(id)
                .orElse(null)));
    }

    public ExpenseDTO updateExcludedFromPlan(Long id, boolean excluded) {
        Expense expense = expenseRepository.findById(id).orElseThrow(NotFoundException::new);
        expense.setExcludedFromPlan(excluded);
        logService.expense(id, LogService.USER, excluded ? "plan ręcznie: wykluczono z planu" : "plan ręcznie: przywrócono do planu");
        return expenseMapper.mapToDto(expenseRepository.save(expense));
    }

    public List<ExpenseDTO> findAllByTransactionDateBetween(LocalDate begin, LocalDate end) {
        return expenseRepository
                .findAllByTransactionDateBetween(begin, end)
                .stream()
                .sorted(getExpenseComparator())
                .map(expenseMapper::mapToDto)
                .toList();
    }

    public List<PieChartExpenseDto> getTop10ExpensesForTimePeriod(LocalDate begin, LocalDate end) {
        Map<String, BigDecimal> sums = expenseRepository.findAllByTransactionDateBetweenWithoutLevels(begin, end, List.of(INVESTMENT_CATEGORY_LEVEL, INCOME_CATEGORY_LEVEL))
                .stream()
                .filter(e -> e.getAmount().signum() < 0) // uncategorised income has no level to exclude it by
                .collect(groupingBy(Expense::getDisplayName,
                        reducing(BigDecimal.ZERO,
                                Expense::getAmount, BigDecimal::add)));

        return sums.entrySet().stream()
                .sorted(BY_ABS_DESC)
                .limit(10)
                .map(e -> new PieChartExpenseDto(e.getKey(), e.getValue()))
                .toList();
    }

    public List<PieChartExpenseDto> getExpensesPerCategoryLeveBetweenDates(LocalDate begin, LocalDate end) {
        return expenseRepository.findSumAmountGroupedByCategoryLevelWithExclusion(begin, end, List.of(INCOME_CATEGORY_LEVEL));
    }

    public GoalChartDTO getInvestmentGoalPieChartData(LocalDate begin, LocalDate end) {

        GoalChartDTO goalDto = new GoalChartDTO();

        expenseRepository.findSumAmountGroupedByCategoryLevelForLevels(begin, end, List.of(INVESTMENT_CATEGORY_LEVEL))
                .stream()
                .findFirst()
                .ifPresent(pieChartExpenseDto -> goalDto.setActual(pieChartExpenseDto.getAmount()));

        goalService.findAllForYearAndCategoryLevel(begin.getYear(), List.of(INVESTMENT_CATEGORY_LEVEL))
                .stream()
                .findFirst()
                .ifPresent(goalDTO -> goalDto.setTarget(goalDTO.getAmount()));

        return goalDto;
    }

    private Comparator<Expense> getExpenseComparator() {
        return (o1, o2) -> {
            if (o1.getCategory().getId().equals(CategoryService.UNKNOWN_CATEGORY) && o2.getCategory().getId().equals(CategoryService.UNKNOWN_CATEGORY)) {
                return o1.getAmount().compareTo(o2.getAmount());
            }
            if (o1.getCategory().getId().equals(CategoryService.UNKNOWN_CATEGORY)) {
                return -1;
            }
            if (o2.getCategory().getId().equals(CategoryService.UNKNOWN_CATEGORY)) {
                return 1;
            }
            return o1.getAmount().compareTo(o2.getAmount());
        };
    }

    public Boolean deleteById(Long id) {
        if (expenseRepository.existsById(id)) {
            expenseRepository.deleteById(id);
            return true;
        }
        return false;
    }

    public boolean matchPurchaseInfo(PurchaseInfoDTO purchaseInfo) {
        String name = purchaseInfo.getName();
        if (name == null || name.isBlank()) {
            // nothing to write and retrying won't add a name: log it and acknowledge the mail
            logService.expense(null, LogService.WARN, "purchase_info bez nazwy produktu, pominięte: %s zł, %s".formatted(
                    purchaseInfo.getPrice(), purchaseInfo.getOrderDate()));
            return true;
        }
        BigDecimal price = new BigDecimal(purchaseInfo.getPrice().replace(',', '.')).negate();
        LocalDate orderDate = LocalDate.parse(purchaseInfo.getOrderDate(),
                DateTimeFormatter.ofPattern("d.MM.yyyy, HH:mm"));
        LocalDate begin = orderDate.minusDays(3);
        LocalDate end = orderDate.plusDays(3);

        // never overwrite another note: candidates are expenses without one, or already noted with this name
        List<Expense> candidates = expenseRepository.findAllByAmountAndTransactionDateBetween(price, begin, end).stream()
                .filter(e -> e.getNote() == null || e.getNote().isBlank() || e.getNote().equals(name))
                .toList();
        // closest to the order date; on a tie the already-noted one, so a re-sent mail (e.g. relabelled when
        // backfilling) is acknowledged, while a repeat purchase still gets the closer bare expense
        Optional<Expense> match = candidates.stream()
                .min(Comparator.<Expense>comparingLong(e -> Math.abs(ChronoUnit.DAYS.between(orderDate, e.getTransactionDate())))
                        .thenComparing(e -> !name.equals(e.getNote())));
        if (match.isPresent() && name.equals(match.get().getNote())) {
            return true;
        }
        if (match.isEmpty()) {
            log.warn("No matching expense found for purchase: name={}, price={}, orderDate={}", purchaseInfo.getName(), purchaseInfo.getPrice(), purchaseInfo.getOrderDate());
            return false;
        }
        Expense matched = match.get();
        matched.setNote(purchaseInfo.getName());
        expenseRepository.save(matched);
        logService.expense(matched.getId(), LogService.INFO, "purchase_info dopasowane: '%s' (%s zł, %s)%s".formatted(
                purchaseInfo.getName(), purchaseInfo.getPrice(), purchaseInfo.getOrderDate(),
                candidates.size() > 1 ? ", wybrano 1 z " + candidates.size() + " kandydatów" : ""));
        log.info("Matched purchase '{}' to expense id={}", purchaseInfo.getName(), matched.getId());
        return true;
    }

    public Map<String, List<MonthCategoryAmountDTO>> getYearlyExpensesGroupedByCategoryLevel(LocalDate begin, LocalDate end) {

        List<MonthCategoryAmountDTO> expensesGroupedExpenses = new ArrayList<>();
        List<MonthCategoryAmountDTO> incomesGroupedExpenses = new ArrayList<>();
        List<MonthCategoryAmountDTO> investmentGroupedExpenses = new ArrayList<>();

        Map<Integer, String> categoryLevels = categoryLevelService.getCategoryLevels();

        expenseRepository.findAllByTransactionDateBetween(begin, end)
                .stream()
                .filter(p -> p.getCategory() != null && p.getCategory().getLevel() != null)
                .collect(groupingBy(
                        Expense::getTransactionMonth,
                        groupingBy(expense -> expense.getCategory().getLevel(), reducing(BigDecimal.ZERO,
                                Expense::getAmount, BigDecimal::add))))
                .forEach((month, value) -> value.forEach((category, amount) -> {
                    MonthCategoryAmountDTO monthCategoryAmountDTO = new MonthCategoryAmountDTO(month, categoryLevels.get(category), amount);
                    if (category.equals(INCOME_CATEGORY_LEVEL)) {
                        incomesGroupedExpenses.add(monthCategoryAmountDTO);
                    } else if (category.equals(INVESTMENT_CATEGORY_LEVEL)) {
                        investmentGroupedExpenses.add(monthCategoryAmountDTO);
                    } else {
                        expensesGroupedExpenses.add(monthCategoryAmountDTO);
                    }
                }));

        addSumColumn(expensesGroupedExpenses);
        addSumColumn(investmentGroupedExpenses);
        addSumColumn(incomesGroupedExpenses);

        expensesGroupedExpenses.stream()
                .collect(groupingBy(
                        MonthCategoryAmountDTO::getMonth, reducing(BigDecimal.ZERO,
                                MonthCategoryAmountDTO::getAmount, BigDecimal::add)))
                .forEach((month, amount) -> expensesGroupedExpenses.add(new MonthCategoryAmountDTO(month, SUM_CATEGORY, amount)));

        return Map.of("incomes", incomesGroupedExpenses, "expenses", expensesGroupedExpenses, "investments", investmentGroupedExpenses);
    }

    public Map<Integer, List<MonthCategoryAmountDTO>> getLivingExpensesComparison(List<String> categoryNames) {
        Map<Integer, List<MonthCategoryAmountDTO>> result = new TreeMap<>();

        if (categoryNames == null || categoryNames.isEmpty()) {
            return result;
        }

        expenseRepository.findAllByCategoryNameIn(categoryNames)
                .stream()
                .filter(e -> e.getAmount().compareTo(BigDecimal.ZERO) < 0)
                .collect(groupingBy(
                        Expense::getTransactionYear,
                        groupingBy(Expense::getTransactionMonth,
                                reducing(BigDecimal.ZERO, Expense::getAmount, BigDecimal::add))))
                .forEach((year, monthMap) -> {
                    List<MonthCategoryAmountDTO> monthlyAmounts = new ArrayList<>();
                    monthMap.forEach((month, amount) ->
                            monthlyAmounts.add(new MonthCategoryAmountDTO(month, String.valueOf(year), amount.abs())));
                    result.put(year, monthlyAmounts);
                });

        return result;
    }

    public List<CategoryTrendDTO> getCategoryTrends() {
        return getCategoryTrends(LocalDate.now());
    }

    List<CategoryTrendDTO> getCategoryTrends(LocalDate today) {
        // windows end with the last full month, the current month is incomplete
        YearMonth lastFullMonth = YearMonth.from(today).minusMonths(1);
        YearMonth last12Start = lastFullMonth.minusMonths(11);
        YearMonth previous12Start = last12Start.minusMonths(12);
        int currentYear = today.getYear();

        Map<String, CategoryTrendDTO> trends = new LinkedHashMap<>();
        expenseRepository.sumNegativeAmountByCategoryAndMonth(List.of(INVESTMENT_CATEGORY_LEVEL, INCOME_CATEGORY_LEVEL))
                .forEach(row -> {
                    String name = (String) row[0];
                    Integer level = ((Number) row[1]).intValue();
                    YearMonth yearMonth = YearMonth.of(((Number) row[2]).intValue(), ((Number) row[3]).intValue());
                    BigDecimal amount = ((BigDecimal) row[4]).abs();

                    CategoryTrendDTO trend = trends.computeIfAbsent(name, n -> CategoryTrendDTO.builder()
                            .category(n)
                            .level(level)
                            .yearly(new TreeMap<>())
                            .last12(BigDecimal.ZERO)
                            .previous12(BigDecimal.ZERO)
                            .build());

                    trend.getYearly().merge(yearMonth.getYear(), amount, BigDecimal::add);
                    if (!yearMonth.isBefore(last12Start) && !yearMonth.isAfter(lastFullMonth)) {
                        trend.setLast12(trend.getLast12().add(amount));
                    } else if (!yearMonth.isBefore(previous12Start) && yearMonth.isBefore(last12Start)) {
                        trend.setPrevious12(trend.getPrevious12().add(amount));
                    }
                });

        trends.values().forEach(trend -> {
            trend.setDiff(trend.getLast12().subtract(trend.getPrevious12()));
            trend.setDiffPercent(trend.getPrevious12().signum() == 0 ? null
                    : trend.getDiff().doubleValue() / trend.getPrevious12().doubleValue());
            trend.setCagr(calculateCagr(trend.getYearly(), currentYear));
        });

        return trends.values().stream()
                .sorted(Comparator.comparing(CategoryTrendDTO::getDiff).reversed())
                .toList();
    }

    private Double calculateCagr(Map<Integer, BigDecimal> yearly, int currentYear) {
        List<Map.Entry<Integer, BigDecimal>> fullYears = yearly.entrySet().stream()
                .filter(e -> e.getKey() < currentYear && e.getValue().signum() > 0)
                .sorted(Map.Entry.comparingByKey())
                .toList();
        if (fullYears.size() < 2) {
            return null;
        }
        Map.Entry<Integer, BigDecimal> first = fullYears.get(0);
        Map.Entry<Integer, BigDecimal> last = fullYears.get(fullYears.size() - 1);
        int span = last.getKey() - first.getKey();
        return Math.pow(last.getValue().doubleValue() / first.getValue().doubleValue(), 1.0 / span) - 1;
    }

    private void addSumColumn(List<MonthCategoryAmountDTO> expenses) {
        expenses.stream()
                .collect(groupingBy(
                        MonthCategoryAmountDTO::getCategory, reducing(BigDecimal.ZERO,
                                MonthCategoryAmountDTO::getAmount, BigDecimal::add)))
                .forEach((category, amount) -> expenses.add(new MonthCategoryAmountDTO(SUM_MONTH, category, amount)));
    }

    public List<PieChartExpenseDto> getExpensesForTimePeriodCategory(LocalDate begin, LocalDate end, String categories) {
        List<String> categoryList = Arrays.asList(categories.split(","));
        Map<String, BigDecimal> sums = expenseRepository.findAllByTransactionDateBetween(begin, end)
                .stream()
                .filter(e -> e.getCategoryName() != null && categoryList.contains(e.getCategoryName()))
                .collect(groupingBy(expense -> expense.getTitle().toLowerCase(),
                        reducing(BigDecimal.ZERO,
                                Expense::getAmount, BigDecimal::add)));

        return sums.entrySet().stream()
                .sorted(BY_ABS_DESC)
                .map(e -> new PieChartExpenseDto(e.getKey(), e.getValue()))
                .toList();
    }

    public List<TreeMapExpenseDto> getExpensesForTimePeriod(LocalDate begin, LocalDate end) {
        var sums = expenseRepository.findAllByTransactionDateBetweenWithoutLevels(begin, end, List.of(INCOME_CATEGORY_LEVEL))
                .stream()
                .filter(e -> e.getCategory() != null && e.getCategory().getLevel() != null)
                .collect(groupingBy(e -> e.getCategory().getLevel(), groupingBy(Expense::getCategoryName, groupingBy(this::normalizeTitle,
                        reducing(BigDecimal.ZERO,
                                Expense::getAmount, BigDecimal::add)))));

        return sums.entrySet().stream()
                .map(levelEntry -> {
                    String levelName = categoryLevelService.getCategoryLevels().get(levelEntry.getKey());
                    List<TreeMapExpenseDto> categoryChildren = levelEntry.getValue().entrySet().stream()
                            .map(categoryEntry -> {
                                // only spending: a title netting to >= 0 (withdrawal, refund) would be drawn
                                // as abs() and added on top instead of subtracted
                                List<TreeMapExpenseDto> titleChildren = categoryEntry.getValue().entrySet().stream()
                                        .filter(title -> title.getValue().signum() < 0)
                                        .map(title -> new TreeMapExpenseDto(title.getKey() + "\n" + categoryEntry.getKey() + "\n" + levelName, title.getValue()))
                                        .toList();
                                return new TreeMapExpenseDto(categoryEntry.getKey(), titleChildren);
                            })
                            .filter(category -> !category.getChildren().isEmpty())
                            .toList();
                    return new TreeMapExpenseDto(levelName, categoryChildren);
                })
                .filter(level -> !level.getChildren().isEmpty())
                .toList();
    }

    private String normalizeTitle(Expense expense) {
        if (expense.getNote() != null && !expense.getNote().isBlank()) {
            return expense.getNote();
        }
        return expense.getTitle()
                .toLowerCase()
                .replaceAll("ref:\\d+", "");
    }

    private Account resolveAccount(Long id) {
        return (id != null && id != -1) ? accountRepository.getReferenceById(id) : null;
    }

    private Beneficiary resolveBeneficiary(Long id) {
        return (id != null && id != -1) ? beneficiaryRepository.getReferenceById(id) : null;
    }

    private static final Comparator<Map.Entry<String, BigDecimal>> BY_ABS_DESC =
            Comparator.comparing((Map.Entry<String, BigDecimal> e) -> e.getValue().abs()).reversed();

    private static Collector<Expense, ?, Map<Integer, Map<String, BigDecimal>>> byMonthAndCategory() {
        return groupingBy(Expense::getTransactionMonth,
                groupingBy(Expense::getCategoryName, reducing(BigDecimal.ZERO, Expense::getAmount, BigDecimal::add)));
    }

    public List<ExpenseDTO> getSinkingFundsExpenses(String accountName) {

        Account account = accountRepository.findByName(accountName);

        return expenseRepository.findAllByAccount(account)
                .stream()
                .map(expenseMapper::mapToDto)
                .toList();
    }
}
