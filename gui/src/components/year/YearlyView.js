import React, {useEffect, useState} from "react";
import {Col, Row, Table} from "react-bootstrap";
import {formatNumber, getMonthName, MONTHS_ARRAY, SUM_CATEGORY, SUM_MONTH} from "../../Utils";
import Main from "../main/Main";
import YearFilter from "./YearFilter";
import SankeyComponent from "../monthlyView/SankeyComponent";
import PictorialBar from "./PictorialBar";
import ExpenseTreeMap from "../monthlyView/ExpenseTreeMap";
import PlanPieChart from "../plan/PlanPieChart";
import ExpensePieChart from "../charts/ExpensePieChart";
import LevelMonthlyChart from "./LevelMonthlyChart";

const YearlyView = () => {
    const [expenses, setExpenses] = useState([]);
    const [treeMapExpenses, setTreeMapExpenses] = useState([]);
    const [investments, setInvestments] = useState([]);
    const [incomes, setIncomes] = useState([]);
    const [categoryLevels, setCategoryLevels] = useState([]);
    const [year, setYear] = useState(new Date().getFullYear());
    const [topExpenses, setTopExpenses] = useState([]);
    const [expensePieData, setExpensePieData] = useState([]);
    const [planChart, setPlanChart] = useState([]);

    useEffect(() => {
        loadTransactions();
        loadTopExpenses();
        loadExpensePieData();
        loadExpenses();
        loadPlanChart();
    }, [year]);

    async function loadTransactions() {
        const response = await fetch(`/budget/expenses/yearGroupedByLevel?year=${year}`);
        const data = await response.json();
        setExpenses(data['expenses']);
        setIncomes(data['incomes']);
        setInvestments(data['investments']);
        setCategoryLevels([...new Set(data['expenses'].map(d => d.category))])
    }

    async function loadTopExpenses() {
        const response = await fetch("/budget/expenses/topExpensesForYear?year=" + year);
        const data = await response.json();
        setTopExpenses(data);
    }

    async function loadExpensePieData() {
        const response = await fetch("/budget/expenses/categoryLevelExpensesForYear?year=" + year);
        const data = await response.json();
        setExpensePieData(data);
    }

    async function loadExpenses() {
        const response = await fetch("/budget/expenses/getExpensesForYear?year=" + year);
        const data = await response.json();
        setTreeMapExpenses(data);
    }

    async function loadPlanChart() {
        const response = await fetch(`/budget/plans/summaryForYear?year=${year}`);
        if (response.ok) {
            setPlanChart(await response.json());
        }
    }

    function ExpenseForMonthAndCategory(filteredTransactions, currMonth, currCategory) {

        let expenseAmount = 0;

        if (!(Object.keys(filteredTransactions).length === 0)) {
            let foundExpense = filteredTransactions.find(e => e.month === currMonth && e.category === currCategory);

            if (foundExpense !== undefined) {
                expenseAmount = foundExpense.amount;
            }
        }
        return <td style={{textAlign: 'right'}}>{formatNumber(expenseAmount)}</td>;
    }

    function getTableRows(transactions, currentCategory) {
        return <>
            {MONTHS_ARRAY.map(currentMonth => ExpenseForMonthAndCategory(transactions, currentMonth, currentCategory))}
            {ExpenseForMonthAndCategory(transactions, SUM_MONTH, currentCategory)}
        </>;
    }

    let body = <>
        <Col sm={11}>
            <h2>{`Wydatki i wpływy za ${year}`}</h2>

            <YearFilter
                year={year}
                formHandler={setYear}
            />

            <Row className="mt-3">
                <Col>
                    <h4>Sumy miesięczne per poziom kategorii</h4>
                    {(() => {
                        return (<Table id="yearly" responsive='sm' striped bordered size="sm">
                            <thead>
                            <tr className='table-info'>
                                <th></th>
                                {
                                    MONTHS_ARRAY.map(month => {
                                        let monthName = getMonthName(month, 'long');
                                        return <th key={month}
                                                   style={{textAlign: "center"}}>{monthName}</th>
                                    })
                                }
                                <th className="summary">{SUM_CATEGORY}</th>
                            </tr>
                            </thead>
                            <tbody>
                            {categoryLevels.map(currentCategory =>
                                <tr key={currentCategory}>
                                    <td>{currentCategory}</td>
                                    {getTableRows(expenses, currentCategory)}
                                </tr>)
                            }
                            </tbody>
                        </Table>);
                    })()}
                </Col>
            </Row>

            <Row className="mt-3">
                <Col>
                    <LevelMonthlyChart expenses={expenses} investments={investments} levels={categoryLevels}
                                       colorOrder={expensePieData.map(d => d.name)}/>
                </Col>
            </Row>

            <Row className="mt-4">
                <Col sm={4}>
                    <h4>Wydatki wg poziomów</h4>
                    <ExpensePieChart data={expensePieData} hueStep={80} legend/>
                </Col>
                {topExpenses.length > 0 && (
                    <Col sm={4}>
                        <h4>Największe wydatki</h4>
                        <ExpensePieChart data={topExpenses}/>
                    </Col>
                )}
                <Col sm={4}>
                    <h4>Zaplanowane & poza planem</h4>
                    {planChart.length > 0 && (
                        <PlanPieChart data={planChart}/>
                    )}
                </Col>
            </Row>
            <Row className={"my-4"}>
                <Col sm={4}>
                    <h4>Cel inwestycyjny</h4>
                    <PictorialBar year={year}/>
                </Col>
            </Row>
            <Row>
                <ExpenseTreeMap expenses={treeMapExpenses}/>
            </Row>

            <SankeyComponent
                year={year}
                month={null}
            />

            <Table responsive='sm' striped bordered size="sm">
                <thead>
                <tr className='table-info'>
                    <th></th>
                    {
                        MONTHS_ARRAY.map(month => {
                            let monthName = getMonthName(month, 'long');
                            return <th key={month}
                                       style={{textAlign: "center"}}>{monthName}</th>
                        })
                    }
                    <th className="summary">{SUM_CATEGORY}</th>
                </tr>
                </thead>
                <tbody>
                <tr>
                    <td>Wpływy</td>
                    {getTableRows(incomes, "Wpływy")}
                </tr>
                <tr>
                    <td>Inwestycje</td>
                    {getTableRows(investments, "Inwestycje")}
                </tr>
                </tbody>
            </Table>
        </Col>
    </>;

    return <Main body={body}/>;
};

export default YearlyView;
