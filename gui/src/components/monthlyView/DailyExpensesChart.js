import React from "react";
import {Bar, BarChart, CartesianGrid, ResponsiveContainer, Tooltip, XAxis, YAxis} from "recharts";

const truncate = text => text?.length > 100 ? text.slice(0, 100) + "…" : text;

const DayTooltip = ({active, payload}) => {
    if (!active || !payload?.length) return null;
    const {day, amount, expenses} = payload[0].payload;
    return (
        <div className="bg-body border rounded p-2 small">
            <strong>{`Dzień ${day}: ${Number(amount).toFixed(2)}`}</strong>
            {(expenses ?? []).map((e, i) => (
                <div key={i} className="d-flex justify-content-between gap-3">
                    <span>{truncate(e.note || e.title)}</span><span>{Number(e.amount).toFixed(2)}</span>
                </div>
            ))}
        </div>
    );
};

const DailyExpensesChart = ({data, year, month}) => {
    const byDay = new Map(data.map(d => [d.day, d]));
    const daysInMonth = new Date(year, month, 0).getDate();
    const chartData = Array.from({length: daysInMonth}, (_, i) => (byDay.get(i + 1) ?? {day: i + 1, amount: 0, expenses: []}));

    return (
        <ResponsiveContainer width="100%" height={300}>
            <BarChart data={chartData}>
                <CartesianGrid strokeDasharray="3 3" vertical={false}/>
                <XAxis dataKey="day" interval={0}/>
                <YAxis width={50}/>
                <Tooltip content={<DayTooltip/>}/>
                <Bar dataKey="amount" fill="#6BBDFF"/>
            </BarChart>
        </ResponsiveContainer>
    );
};

export default DailyExpensesChart;
