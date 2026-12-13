import React from "react";
import {Bar, BarChart, CartesianGrid, Legend, ResponsiveContainer, Tooltip, XAxis, YAxis} from "recharts";

const NO_LEVEL = "bez poziomu";

const truncate = text => text?.length > 100 ? text.slice(0, 100) + "…" : text;

const DayTooltip = ({active, payload}) => {
    if (!active || !payload?.length) return null;
    const {day, amount, expenses} = payload[0].payload;
    return (
        <div className="bg-body border rounded p-2 small">
            <strong>{`Dzień ${day}: ${Number(amount).toFixed(2)}`}</strong>
            {(expenses ?? []).map((e, i) => (
                <div key={i} className="d-flex justify-content-between gap-3">
                    <span>{truncate(e.note || e.title)} <span className="text-muted">({e.level ?? NO_LEVEL})</span></span>
                    <span>{Number(e.amount).toFixed(2)}</span>
                </div>
            ))}
        </div>
    );
};

// colorOrder = kolejność poziomów z wykresu kołowego (hueStep 80), żeby ten sam poziom miał ten sam kolor
const DailyExpensesChart = ({data, year, month, colorOrder = []}) => {
    const byDay = new Map(data.map(d => [d.day, d]));
    const daysInMonth = new Date(year, month, 0).getDate();
    const levels = [...new Set(data.flatMap(d => (d.expenses ?? []).map(e => e.level ?? NO_LEVEL)))];
    const color = (l, i) => l === NO_LEVEL ? "#adb5bd"
        : `hsl(${80 * (colorOrder.includes(l) ? colorOrder.indexOf(l) : colorOrder.length + i)}, 70%, 50%)`;

    const chartData = Array.from({length: daysInMonth}, (_, i) => {
        const row = {...(byDay.get(i + 1) ?? {day: i + 1, amount: 0, expenses: []})};
        (row.expenses ?? []).forEach(e => {
            const l = e.level ?? NO_LEVEL;
            row[l] = (row[l] ?? 0) + Number(e.amount);
        });
        return row;
    });

    return (
        <ResponsiveContainer width="100%" height={300}>
            <BarChart data={chartData}>
                <CartesianGrid strokeDasharray="3 3" vertical={false}/>
                <XAxis dataKey="day" interval={0}/>
                <YAxis width={50}/>
                <Tooltip content={<DayTooltip/>}/>
                <Legend/>
                {levels.map((l, i) => <Bar key={l} dataKey={l} stackId="levels" fill={color(l, i)}/>)}
            </BarChart>
        </ResponsiveContainer>
    );
};

export default DailyExpensesChart;
