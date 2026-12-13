import React from "react";
import {Bar, BarChart, CartesianGrid, Legend, ResponsiveContainer, Tooltip, XAxis, YAxis} from "recharts";
import {formatNumber, getMonthName, MONTHS_ARRAY, SUM_CATEGORY} from "../../Utils";

const INVESTMENTS = 'Inwestycje';

// colorOrder = kolejność poziomów z wykresu kołowego (hueStep 80), żeby ten sam poziom miał ten sam kolor
const LevelMonthlyChart = ({expenses, investments = [], levels, colorOrder = []}) => {
    const shown = levels.filter(l => l !== SUM_CATEGORY);
    const hue = (l, i) => 80 * (colorOrder.includes(l) ? colorOrder.indexOf(l) : colorOrder.length + i);
    const data = MONTHS_ARRAY.map(month => {
        const row = {month: getMonthName(month, 'short')};
        shown.forEach(l => row[l] = -(expenses.find(e => e.month === month && e.category === l)?.amount ?? 0));
        row[INVESTMENTS] = -(investments.find(e => e.month === month && e.category === INVESTMENTS)?.amount ?? 0);
        return row;
    });

    // ponytail: jeden skrajny miesiąc (np. zamknięcie inwestycji → spłata kredytu) spłaszczał resztę;
    // oś do 1,5 × drugiego największego miesiąca, wyższe ucięte (tooltip pokazuje prawdziwą kwotę)
    // per miesiąc, bo wypłata z inwestycji i spłata kredytu są w tym samym miesiącu
    const extents = data.map(r => {
        const v = shown.map(l => r[l]);
        return Math.max(v.filter(x => x > 0).reduce((a, b) => a + b, 0), -v.filter(x => x < 0).reduce((a, b) => a + b, 0), Math.abs(r[INVESTMENTS]));
    }).sort((a, b) => b - a);
    const cap = Math.ceil(1.5 * (extents[1] ?? 0) / 1000) * 1000;
    const clip = extents[0] > cap && cap > 0;

    return (
        <ResponsiveContainer width="100%" height={350}>
            <BarChart data={data}>
                <CartesianGrid strokeDasharray="3 3" vertical={false}/>
                <XAxis dataKey="month" interval={0}/>
                <YAxis width={60} allowDataOverflow={clip}
                       domain={clip ? [min => Math.max(min, -cap), max => Math.min(max, cap)] : ['auto', 'auto']}/>
                <Tooltip formatter={v => formatNumber(v)}/>
                <Legend/>
                {shown.map((l, i) =>
                    <Bar key={l} dataKey={l} stackId="levels" fill={`hsl(${hue(l, i)}, 70%, 50%)`}/>)}
                <Bar dataKey={INVESTMENTS} fill={`hsl(${hue(INVESTMENTS, shown.length)}, 70%, 50%)`}/>
            </BarChart>
        </ResponsiveContainer>
    );
};

export default LevelMonthlyChart;
