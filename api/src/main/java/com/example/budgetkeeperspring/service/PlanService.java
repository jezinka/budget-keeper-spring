package com.example.budgetkeeperspring.service;

import com.example.budgetkeeperspring.dto.*;
import com.example.budgetkeeperspring.entity.Expense;
import com.example.budgetkeeperspring.entity.Plan;
import com.example.budgetkeeperspring.entity.PlannedExpense;
import com.example.budgetkeeperspring.entity.RecurringPlannedExpense;
import com.example.budgetkeeperspring.exception.NotFoundException;
import com.example.budgetkeeperspring.mapper.ExpenseMapper;
import com.example.budgetkeeperspring.mapper.PlanMapper;
import com.example.budgetkeeperspring.mapper.RecurringPlannedExpenseMapper;
import com.example.budgetkeeperspring.repository.ExpenseRepository;
import com.example.budgetkeeperspring.repository.PlanRepository;
import com.example.budgetkeeperspring.repository.PlannedExpenseRepository;
import com.example.budgetkeeperspring.repository.RecurringPlannedExpenseRepository;
import com.example.budgetkeeperspring.utils.FileService;
import com.opencsv.CSVReader;
import com.opencsv.exceptions.CsvValidationException;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.FileReader;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.stream.Stream;

import static com.example.budgetkeeperspring.service.CategoryLevelService.INVESTMENT_CATEGORY_LEVEL;

@RequiredArgsConstructor
@Service
public class PlanService {
    private final PlanRepository planRepository;
    private final PlannedExpenseRepository plannedExpenseRepository;
    private final ExpenseRepository expenseRepository;
    private final ExpenseMapper expenseMapper;
    private final PlanMapper planMapper;
    private final RecurringPlannedExpenseMapper recurringPlannedExpenseMapper;
    private final RecurringPlannedExpenseRepository recurringPlannedExpenseRepository;
    private final LogService logService;

    public List<PlanDTO> findAll() {
        return planRepository.findAll().stream().map(planMapper::mapToDto).toList();
    }

    public List<PlanAdminSummaryDTO> findAllAdminSummaries() {
        return planRepository.findAllAdminSummaries(INVESTMENT_CATEGORY_LEVEL).stream()
                .map(row -> new PlanAdminSummaryDTO(
                        ((Number) row[0]).intValue(),
                        ((Number) row[1]).intValue(),
                        ((Number) row[2]).intValue(),
                        (BigDecimal) row[3],
                        (BigDecimal) row[4],
                        (BigDecimal) row[5],
                        (BigDecimal) row[6],
                        ((Number) row[7]).longValue(),
                        ((Number) row[8]).longValue()))
                .toList();
    }

    public PlanDTO findById(Integer id) {
        return planMapper.mapToDto(findPlanById(id));
    }

    public PlanDTO create(PlanDTO dto) {
        YearMonth month = YearMonth.of(dto.getYear(), dto.getMonth());
        if (planRepository.findByStartDate(month.atDay(1)).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Plan already exists for this month");
        }
        Plan plan = new Plan();
        planMapper.updatePlanFromDto(dto, plan);
        plan = planRepository.save(plan);
        applyRecurringPayments(plan);
        return planMapper.mapToDto(plan);
    }

    public PlanDTO update(Integer id, PlanDTO dto) {
        Plan plan = findPlanById(id);
        YearMonth month = YearMonth.of(dto.getYear(), dto.getMonth());
        planRepository.findByStartDate(month.atDay(1))
                .filter(existing -> !existing.getId().equals(id))
                .ifPresent(existing -> {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "Plan already exists for this month");
                });
        planMapper.updatePlanFromDto(dto, plan);
        return planMapper.mapToDto(planRepository.save(plan));
    }

    @Transactional
    public void delete(Integer id) {
        List<PlannedExpense> plannedExpenses = plannedExpenseRepository.findAllByPlanId(id);
        List<Expense> expenses = expenseRepository.findAllByPlannedExpensePlanId(id);
        expenses.forEach(expense -> expense.setPlannedExpense(null));
        expenseRepository.saveAll(expenses);
        plannedExpenseRepository.deleteAll(plannedExpenses);
        planRepository.delete(findPlanById(id));
    }

    public List<PlannedExpenseDTO> findPlannedExpenses(Integer planId) {
        findPlanById(planId);
        return plannedExpenseRepository.findAllByPlanId(planId).stream().map(planMapper::mapToDto).toList();
    }

    public PlannedExpenseDTO findPlannedExpense(Integer id) {
        return planMapper.mapToDto(plannedExpense(id));
    }

    public PlannedExpenseDTO createPlannedExpense(PlannedExpenseDTO dto) {
        PlannedExpense plannedExpense = new PlannedExpense();
        planMapper.updatePlannedExpenseFromDto(dto, findPlanById(dto.getPlanId()), plannedExpense);
        return planMapper.mapToDto(plannedExpenseRepository.save(plannedExpense));
    }

    @Transactional
    public void importPlannedExpenses(Integer planId, MultipartFile file) {
        Plan plan = findPlanById(planId);
        try (CSVReader reader = new CSVReader(new FileReader(FileService.getTempFile(file)))) {
            String[] header = reader.readNext();
            boolean hasDueDate = Arrays.equals(header, new String[]{"Kategoria", "Kwota", "Termin"});
            if (!Arrays.equals(header, new String[]{"Kategoria", "Kwota"}) && !hasDueDate) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "CSV headers must be: Kategoria,Kwota[,Termin]");
            }
            List<PlannedExpense> plannedExpenses = new ArrayList<>();
            String[] row;
            while ((row = reader.readNext()) != null) {
                if (row.length != (hasDueDate ? 3 : 2) || row[0].isBlank()) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Each CSV row must contain a name and amount");
                }
                BigDecimal amount = new BigDecimal(row[1].replace(",", "."));
                if (amount.signum() <= 0) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Planned expense amount must be positive");
                }
                PlannedExpense plannedExpense = new PlannedExpense();
                plannedExpense.setPlan(plan);
                plannedExpense.setName(row[0]);
                plannedExpense.setAmount(amount);
                if (hasDueDate && !row[2].isBlank()) {
                    plannedExpense.setDueDate(LocalDate.parse(row[2]));
                }
                plannedExpenses.add(plannedExpense);
            }
            plannedExpenseRepository.saveAll(plannedExpenses);
        } catch (IOException | CsvValidationException | NumberFormatException | DateTimeParseException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid CSV file", exception);
        }
    }

    public PlannedExpenseDTO updatePlannedExpense(Integer id, PlannedExpenseDTO dto) {
        PlannedExpense plannedExpense = plannedExpense(id);
        planMapper.updatePlannedExpenseFromDto(dto, findPlanById(dto.getPlanId()), plannedExpense);
        return planMapper.mapToDto(plannedExpenseRepository.save(plannedExpense));
    }

    public PlannedExpenseDTO updatePaid(Integer id, boolean paid) {
        PlannedExpense plannedExpense = plannedExpense(id);
        plannedExpense.setPaid(paid);
        return planMapper.mapToDto(plannedExpenseRepository.save(plannedExpense));
    }

    public List<RecurringPlannedExpenseDTO> findRecurringPayments() {
        return recurringPlannedExpenseRepository.findAll().stream().map(recurringPlannedExpenseMapper::mapToDto).toList();
    }

    public RecurringPlannedExpenseDTO createRecurringPayment(RecurringPlannedExpenseDTO dto) {
        RecurringPlannedExpense recurringPayment = new RecurringPlannedExpense();
        recurringPlannedExpenseMapper.updateFromDto(dto, recurringPayment);
        return recurringPlannedExpenseMapper.mapToDto(recurringPlannedExpenseRepository.save(recurringPayment));
    }

    public RecurringPlannedExpenseDTO updateRecurringPayment(Integer id, RecurringPlannedExpenseDTO dto) {
        RecurringPlannedExpense recurringPayment = recurringPlannedExpenseRepository.findById(id).orElseThrow(NotFoundException::new);
        recurringPlannedExpenseMapper.updateFromDto(dto, recurringPayment);
        return recurringPlannedExpenseMapper.mapToDto(recurringPlannedExpenseRepository.save(recurringPayment));
    }

    public void deleteRecurringPayment(Integer id) {
        recurringPlannedExpenseRepository.deleteById(id);
    }

    @Transactional
    public RecurringPlannedExpenseDTO convertPlannedExpenseToRecurring(Integer plannedExpenseId) {
        PlannedExpense plannedExpense = plannedExpense(plannedExpenseId);
        if (plannedExpense.getRecurringPayment() != null) {
            return recurringPlannedExpenseMapper.mapToDto(plannedExpense.getRecurringPayment());
        }
        RecurringPlannedExpense recurringPayment = createRecurringPayment(
                plannedExpense.getName(), plannedExpense.getAmount(),
                plannedExpense.getDueDate() == null ? plannedExpense.getPlan().getStartDate().getDayOfMonth() : plannedExpense.getDueDate().getDayOfMonth(),
                plannedExpense.isSinglePayment());
        plannedExpense.setRecurringPayment(recurringPayment);
        plannedExpenseRepository.save(plannedExpense);
        return recurringPlannedExpenseMapper.mapToDto(recurringPayment);
    }

    @Transactional
    public RecurringPlannedExpenseDTO convertUnplannedExpenseToRecurring(Integer planId, Long expenseId) {
        Plan plan = findPlanById(planId);
        Expense expense = expenseRepository.findById(expenseId).orElseThrow(NotFoundException::new);
        validateExpenseForPlan(expense, plan);
        RecurringPlannedExpense recurringPayment = createRecurringPayment(
                expense.getTitle() == null || expense.getTitle().isBlank() ? "Wydatek cykliczny" : expense.getTitle(),
                expense.getAmount().abs(), expense.getTransactionDate().getDayOfMonth(), true);
        PlannedExpense plannedExpense = plannedExpenseRepository.save(recurringPlannedExpenseMapper.mapToPlannedExpense(plan, recurringPayment));
        expense.setPlannedExpense(plannedExpense);
        expenseRepository.save(expense);
        logPlan(expense, "nowa pozycja cykliczna", plannedExpense);
        return recurringPlannedExpenseMapper.mapToDto(recurringPayment);
    }

    @Transactional
    public void applyRecurringPayments(Integer planId) {
        applyRecurringPayments(findPlanById(planId));
    }

    @Transactional
    public void deletePlannedExpense(Integer id) {
        PlannedExpense plannedExpense = plannedExpense(id);
        List<Expense> expenses = plannedExpense.getExpenses().stream().toList();
        expenses.forEach(expense -> expense.setPlannedExpense(null));
        expenseRepository.saveAll(expenses);
        expenses.forEach(expense -> logPlan(expense, "usunięto pozycję", plannedExpense));
        plannedExpenseRepository.delete(plannedExpense);
    }

    @Transactional
    public PlannedExpenseDTO markExpenseAsPlanned(Integer planId, Long expenseId) {
        Plan plan = findPlanById(planId);
        Expense expense = expenseRepository.findById(expenseId).orElseThrow(NotFoundException::new);
        if (expense.getAmount().signum() >= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only an expense can be planned");
        }
        if (expense.getPlannedExpense() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Expense is already planned");
        }
        if (expense.getTransactionDate().isBefore(plan.getStartDate()) || expense.getTransactionDate().isAfter(plan.getEndDate())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Expense date must be within the plan month");
        }
        PlannedExpense plannedExpense = new PlannedExpense();
        plannedExpense.setPlan(plan);
        plannedExpense.setAmount(expense.getAmount().abs());
        plannedExpense.setName(expense.getTitle());
        expense.setPlannedExpense(plannedExpenseRepository.save(plannedExpense));
        expenseRepository.save(expense);
        logPlan(expense, "nowa pozycja", expense.getPlannedExpense());
        return planMapper.mapToDto(expense.getPlannedExpense());
    }

    @Transactional
    public void assignExpenseToPlannedExpense(Integer plannedExpenseId, Long expenseId) {
        assignExpensesToPlannedExpense(plannedExpenseId, List.of(expenseId));
    }

    @Transactional
    public void assignExpensesToPlannedExpense(Integer plannedExpenseId, List<Long> expenseIds) {
        PlannedExpense plannedExpense = plannedExpense(plannedExpenseId);
        List<Expense> expenses = expenses(expenseIds);
        expenses.forEach(expense -> validateExpenseForPlan(expense, plannedExpense.getPlan()));
        expenses.forEach(expense -> expense.setPlannedExpense(plannedExpense));
        expenses.forEach(expense -> logPlan(expense, "przypisano do", plannedExpense));
        plannedExpense.setPaid(plannedExpense.isPaid() || isCovered(plannedExpense, Stream.concat(plannedExpense.getExpenses().stream(), expenses.stream())));
        expenseRepository.saveAll(expenses);
    }

    @Transactional
    public PlannedExpenseDTO createPlannedExpenseFromExpenses(Integer planId, List<Long> expenseIds) {
        Plan plan = findPlanById(planId);
        List<Expense> expenses = expenses(expenseIds);
        expenses.forEach(expense -> validateExpenseForPlan(expense, plan));
        PlannedExpense plannedExpense = new PlannedExpense();
        plannedExpense.setPlan(plan);
        plannedExpense.setName("Wybrane wydatki");
        plannedExpense.setAmount(expenses.stream().map(Expense::getAmount).map(BigDecimal::abs).reduce(BigDecimal.ZERO, BigDecimal::add));
        plannedExpense.setPaid(true);
        plannedExpenseRepository.save(plannedExpense);
        expenses.forEach(expense -> expense.setPlannedExpense(plannedExpense));
        expenseRepository.saveAll(expenses);
        expenses.forEach(expense -> logPlan(expense, "nowa pozycja", plannedExpense));
        return planMapper.mapToDto(plannedExpense);
    }

    @Transactional
    public void unassignExpenseFromPlannedExpense(Integer plannedExpenseId, Long expenseId) {
        Expense expense = expenseRepository.findById(expenseId).orElseThrow(NotFoundException::new);
        if (expense.getPlannedExpense() == null || !expense.getPlannedExpense().getId().equals(plannedExpenseId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Expense is not assigned to this planned expense");
        }
        PlannedExpense plannedExpense = expense.getPlannedExpense();
        logPlan(expense, "odpięto od", plannedExpense);
        expense.setPlannedExpense(null);
        // Odpięcie cofa "paid" (także ustawione ręcznie), jeśli reszta wydatków nie pokrywa kwoty.
        plannedExpense.setPaid(isCovered(plannedExpense, plannedExpense.getExpenses().stream().filter(other -> other != expense)));
        expenseRepository.save(expense);
    }

    private static boolean isCovered(PlannedExpense plannedExpense, Stream<Expense> assignedExpenses) {
        BigDecimal assigned = assignedExpenses.distinct()
                .map(Expense::getAmount).map(BigDecimal::abs).reduce(BigDecimal.ZERO, BigDecimal::add);
        return assigned.compareTo(plannedExpense.getAmount()) >= 0;
    }

    private void logPlan(Expense expense, String action, PlannedExpense plannedExpense) {
        logService.expense(expense.getId(), LogService.USER, "plan ręcznie: %s '%s' (#%d)".formatted(action, plannedExpense.getName(), plannedExpense.getId()));
    }

    public List<ExpenseDTO> findExpensesForPlan(Integer planId) {
        findPlanById(planId);
        return expenseRepository.findAllByPlannedExpensePlanId(planId).stream().map(expenseMapper::mapToDto).toList();
    }

    public List<ExpenseDTO> findUnplannedExpenses(int year, int month) {
        YearMonth selectedMonth = YearMonth.of(year, month);
        return withoutInvestments(expenseRepository.findAllUnplannedByTransactionDateBetween(selectedMonth.atDay(1), selectedMonth.atEndOfMonth()))
                .stream().map(expenseMapper::mapToDto).toList();
    }

    public PlanSummaryDTO summary(int year, int month) {
        YearMonth selectedMonth = YearMonth.of(year, month);
        LocalDate begin = selectedMonth.atDay(1);
        LocalDate end = selectedMonth.atEndOfMonth();
        Plan plan = planRepository.findByStartDate(begin).orElse(null);
        List<PlannedExpense> plannedExpenses = plan == null ? List.of() : plannedExpenseRepository.findAllByPlanId(plan.getId());
        List<Expense> plannedTransactions = plan == null ? List.of() :
                includedInPlan(withoutInvestments(expenseRepository.findAllPlannedByTransactionDateBetweenAndPlanId(begin, end, plan.getId())));
        List<Expense> unplannedExpenses = withoutInvestments(expenseRepository.findAllUnplannedByTransactionDateBetween(begin, end));
        List<Expense> includedUnplannedExpenses = includedInPlan(unplannedExpenses);

        BigDecimal plannedAmount = expenseAmount(plannedTransactions);
        BigDecimal unplannedAmount = expenseAmount(includedUnplannedExpenses);
        List<PieChartExpenseDto> plannedVsUnplanned = plannedVsUnplanned(plannedExpenses, plannedTransactions, includedUnplannedExpenses);
        BigDecimal paidPlannedAmount = plannedExpenses.stream().filter(PlannedExpense::isPaid)
                .map(plannedExpense -> spentAmount(plannedExpense, plannedTransactions))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal remainingPlannedAmount = plannedExpenses.stream().filter(plannedExpense -> !plannedExpense.isPaid())
                .map(plannedExpense -> plannedExpense.getAmount().subtract(spentAmount(plannedExpense, plannedTransactions)).max(BigDecimal.ZERO))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        long paidPlannedCount = plannedExpenses.stream().filter(PlannedExpense::isPaid).count();
        long remainingPlannedCount = plannedExpenses.size() - paidPlannedCount;
        Map<Long, CategoryPlanSummaryDTO> categories = new LinkedHashMap<>();
        addActualAmounts(categories, plannedTransactions, true);
        addActualAmounts(categories, includedUnplannedExpenses, false);
        addPlannedAmounts(categories, plannedExpenses, plannedTransactions);

        return new PlanSummaryDTO(
                plan == null ? null : planMapper.mapToDto(plan),
                plannedExpenses.stream().map(planMapper::mapToDto).toList(),
                plannedTransactions.stream().map(expenseMapper::mapToDto).toList(),
                unplannedExpenses.stream().map(expenseMapper::mapToDto).toList(),
                paidPlannedAmount,
                remainingPlannedAmount,
                paidPlannedCount,
                remainingPlannedCount,
                plannedAmount,
                unplannedAmount,
                plannedVsUnplanned,
                categories.values().stream().sorted(Comparator.comparing(CategoryPlanSummaryDTO::getCategoryName)).toList());
    }

    public List<PieChartExpenseDto> summaryForYear(int year) {
        LocalDate begin = LocalDate.of(year, 1, 1);
        LocalDate end = LocalDate.of(year, 12, 31);
        List<Integer> planIds = planRepository.findAllByStartDateBetween(begin, end).stream().map(Plan::getId).toList();
        List<PlannedExpense> plannedExpenses = planIds.isEmpty() ? List.of() : plannedExpenseRepository.findAllByPlanIdIn(planIds);
        List<Expense> plannedTransactions = planIds.isEmpty() ? List.of() :
                includedInPlan(withoutInvestments(expenseRepository.findAllPlannedByTransactionDateBetweenAndPlanIdIn(begin, end, planIds)));
        List<Expense> includedUnplannedExpenses = includedInPlan(withoutInvestments(expenseRepository.findAllUnplannedByTransactionDateBetween(begin, end)));

        return plannedVsUnplanned(plannedExpenses, plannedTransactions, includedUnplannedExpenses);
    }

    private List<PieChartExpenseDto> plannedVsUnplanned(List<PlannedExpense> plannedExpenses, List<Expense> plannedTransactions,
                                                        List<Expense> includedUnplannedExpenses) {
        BigDecimal withinPlanAmount = plannedExpenses.stream()
                .map(plannedExpense -> spentAmount(plannedExpense, plannedTransactions).min(plannedExpense.getAmount()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal overPlanAmount = plannedExpenses.stream()
                .map(plannedExpense -> spentAmount(plannedExpense, plannedTransactions).subtract(plannedExpense.getAmount()).max(BigDecimal.ZERO))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal unplannedAmount = expenseAmount(includedUnplannedExpenses);
        return List.of(new PieChartExpenseDto("Zaplanowane", withinPlanAmount),
                new PieChartExpenseDto("Przekroczony plan", overPlanAmount),
                new PieChartExpenseDto("Niezaplanowane", unplannedAmount));
    }

    private void addActualAmounts(Map<Long, CategoryPlanSummaryDTO> categories, List<Expense> expenses, boolean planned) {
        expenses.stream().filter(expense -> expense.getCategory() != null && expense.getAmount().signum() < 0).forEach(expense -> {
            var category = expense.getCategory();
            CategoryPlanSummaryDTO summary = categories.computeIfAbsent(category.getId(), id ->
                    new CategoryPlanSummaryDTO(id, category.getName(), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO));
            if (planned) {
                summary.setPlannedExpenseAmount(summary.getPlannedExpenseAmount().add(expense.getAmount().abs()));
            } else {
                summary.setUnplannedExpenseAmount(summary.getUnplannedExpenseAmount().add(expense.getAmount().abs()));
            }
        });
    }

    private void addPlannedAmounts(Map<Long, CategoryPlanSummaryDTO> categories, List<PlannedExpense> plannedExpenses,
                                   List<Expense> plannedTransactions) {
        plannedExpenses.forEach(plannedExpense -> {
            List<Expense> expenses = plannedTransactions.stream()
                    .filter(expense -> expense.getPlannedExpense().getId().equals(plannedExpense.getId()))
                    // Uncategorized expenses carry UNKNOWN_CATEGORY, not null: they must not decide the plan item's category.
                    .filter(expense -> expense.getCategory() != null && expense.getCategory().getId() != CategoryService.UNKNOWN_CATEGORY)
                    .toList();
            if (expenses.stream().map(expense -> expense.getCategory().getId()).distinct().count() != 1) {
                return;
            }
            var category = expenses.get(0).getCategory();
            CategoryPlanSummaryDTO summary = categories.computeIfAbsent(category.getId(), id ->
                    new CategoryPlanSummaryDTO(id, category.getName(), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO));
            summary.setPlannedAmount(summary.getPlannedAmount().add(plannedExpense.getAmount()));
        });
    }

    private BigDecimal expenseAmount(List<Expense> expenses) {
        return expenses.stream().map(Expense::getAmount).filter(amount -> amount.signum() < 0)
                .map(BigDecimal::abs).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private BigDecimal spentAmount(PlannedExpense plannedExpense, List<Expense> expenses) {
        return expenses.stream()
                .filter(expense -> expense.getPlannedExpense().getId().equals(plannedExpense.getId()))
                .map(Expense::getAmount).filter(amount -> amount.signum() < 0)
                .map(BigDecimal::abs).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private List<Expense> withoutInvestments(List<Expense> expenses) {
        return expenses.stream().filter(expense -> expense.getCategory() == null ||
                !INVESTMENT_CATEGORY_LEVEL.equals(expense.getCategory().getLevel())).toList();
    }

    private List<Expense> includedInPlan(List<Expense> expenses) {
        return expenses.stream().filter(expense -> !expense.isExcludedFromPlan()).toList();
    }

    private Plan findPlanById(Integer id) {
        return planRepository.findById(id).orElseThrow(NotFoundException::new);
    }

    private PlannedExpense plannedExpense(Integer id) {
        return plannedExpenseRepository.findById(id).orElseThrow(NotFoundException::new);
    }

    private List<Expense> expenses(List<Long> expenseIds) {
        if (expenseIds == null || expenseIds.isEmpty() || new HashSet<>(expenseIds).size() != expenseIds.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Select one or more unique expenses");
        }
        List<Expense> expenses = expenseRepository.findAllById(expenseIds);
        if (expenses.size() != expenseIds.size()) {
            throw new NotFoundException();
        }
        return expenses;
    }

    private void validateExpenseForPlan(Expense expense, Plan plan) {
        if (expense.getAmount().signum() >= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only an expense can be planned");
        }
        if (expense.getPlannedExpense() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Expense is already planned");
        }
        if (expense.getTransactionDate().isBefore(plan.getStartDate()) || expense.getTransactionDate().isAfter(plan.getEndDate())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Expense date must be within the plan month");
        }
    }


    private void applyRecurringPayments(Plan plan) {
        List<PlannedExpense> plannedExpenses = recurringPlannedExpenseRepository.findAllByActiveTrueOrderByDueDayAscNameAsc().stream()
                .filter(recurringPayment -> !plannedExpenseRepository.existsByPlan_IdAndRecurringPayment_Id(plan.getId(), recurringPayment.getId()))
                .map(recurringPayment -> recurringPlannedExpenseMapper.mapToPlannedExpense(plan, recurringPayment))
                .toList();
        plannedExpenseRepository.saveAll(plannedExpenses);
    }


    private RecurringPlannedExpense createRecurringPayment(String name, BigDecimal amount, int dueDay, boolean singlePayment) {
        RecurringPlannedExpense recurringPayment = new RecurringPlannedExpense();
        recurringPayment.setName(name);
        recurringPayment.setAmount(amount);
        recurringPayment.setDueDay(dueDay);
        recurringPayment.setSinglePayment(singlePayment);
        return recurringPlannedExpenseRepository.save(recurringPayment);
    }

}
