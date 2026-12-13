import React from "react";
import {Bar, BarChart, CartesianGrid, Legend, ResponsiveContainer, Tooltip, XAxis, YAxis} from "recharts";
import {formatNumber, getMonthName, MONTHS_ARRAY, SUM_CATEGORY} from "../../Utils";

const LevelMonthlyChart = ({expenses, levels}) => {
    const shown = levels.filter(l => l !== SUM_CATEGORY);
    const data = MONTHS_ARRAY.map(month => {
        const row = {month: getMonthName(month, 'short')};
        shown.forEach(l => row[l] = -(expenses.find(e => e.month === month && e.category === l)?.amount ?? 0));
        return row;
    });

    return (
        <ResponsiveContainer width="100%" height={350}>
            <BarChart data={data}>
                <CartesianGrid strokeDasharray="3 3" vertical={false}/>
                <XAxis dataKey="month" interval={0}/>
                <YAxis width={60}/>
                <Tooltip formatter={v => formatNumber(v)}/>
                <Legend/>
                {shown.map((l, i) =>
                    <Bar key={l} dataKey={l} stackId="levels" fill={`hsl(${i * 80}, 70%, 50%)`}/>)}
            </BarChart>
        </ResponsiveContainer>
    );
};

export default LevelMonthlyChart;
