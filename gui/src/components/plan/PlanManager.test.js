import React from "react";
import {fireEvent, render, screen, waitFor} from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import {MemoryRouter} from "react-router-dom";
import PlanManager from "./PlanManager";

vi.mock("../main/Main", () => ({default: ({body}) => body}));
vi.mock("./PlanPieChart", () => ({default: () => null}));

const summary = {
    plan: {id: 7},
    plannedExpenses: [],
    plannedExpenseTransactions: [],
    unplannedExpenses: [],
    categories: [],
    plannedVsUnplanned: [],
    remainingPlannedAmount: 0,
    remainingPlannedCount: 0,
    paidPlannedAmount: 0,
    paidPlannedCount: 0
};

const response = body => ({ok: true, json: async () => body});

describe("PlanManager", () => {
    beforeEach(() => {
        global.fetch = vi.fn((url) => {
            if (url.startsWith("/budget/plans/summary")) return Promise.resolve(response(summary));
            if (url === "/budget/recurringPlannedExpenses") return Promise.resolve(response([]));
            return Promise.resolve(response({}));
        });
    });

    afterEach(() => {
        summary.plan = {id: 7};
        summary.plannedExpenses = [];
        vi.restoreAllMocks();
    });

    it("creates a planned expense from the form", async () => {
        const user = userEvent.setup();
        render(<MemoryRouter future={{v7_startTransition: true, v7_relativeSplatPath: true}}><PlanManager/></MemoryRouter>);

        await user.click(await screen.findByRole("button", {name: "Dodaj do planu"}));
        await user.type(await screen.findByLabelText("Kwota"), "12.50");
        await user.type(screen.getByLabelText("Nazwa"), "Internet");
        fireEvent.change(screen.getByLabelText("Termin"), {target: {value: "2026-10-15"}});
        await user.click(screen.getByRole("button", {name: "Dodaj"}));

        await waitFor(() => expect(fetch).toHaveBeenCalledWith("/budget/plannedExpenses", expect.any(Object)));
        const [, request] = fetch.mock.calls.find(([url]) => url === "/budget/plannedExpenses");
        expect(request.method).toBe("POST");
        expect(request.headers).toEqual({"Content-Type": "application/json"});
        expect(JSON.parse(request.body)).toEqual({planId: 7, amount: 12.5, name: "Internet", dueDate: "2026-10-15"});
        await waitFor(() => expect(screen.queryByLabelText("Kwota")).toBeNull());
    });

    it("offers creating a plan when the month has none", async () => {
        summary.plan = null;
        render(<MemoryRouter future={{v7_startTransition: true, v7_relativeSplatPath: true}}><PlanManager/></MemoryRouter>);

        expect(await screen.findByRole("button", {name: "Utwórz plan"})).toBeTruthy();
        expect(screen.queryByRole("button", {name: "Dodaj do planu"})).toBeNull();
    });

    it("clears the add form after cancel", async () => {
        const user = userEvent.setup();
        render(<MemoryRouter future={{v7_startTransition: true, v7_relativeSplatPath: true}}><PlanManager/></MemoryRouter>);

        await user.click(await screen.findByRole("button", {name: "Dodaj do planu"}));
        await user.type(await screen.findByLabelText("Kwota"), "12.50");
        await user.click(screen.getByRole("button", {name: "Anuluj"}));
        await waitFor(() => expect(screen.queryByLabelText("Kwota")).toBeNull());

        await user.click(screen.getByRole("button", {name: "Dodaj do planu"}));
        expect((await screen.findByLabelText("Kwota")).value).toBe("");
    });

    it("marks a planned expense as an envelope, not a single transfer", async () => {
        summary.plannedExpenses = [{id: 3, planId: 7, name: "Jedzenie na mieście", amount: 400, paid: false, singlePayment: true, spent: 0, difference: 400}];
        render(<MemoryRouter future={{v7_startTransition: true, v7_relativeSplatPath: true}}><PlanManager/></MemoryRouter>);

        fireEvent.click(await screen.findByTitle("Edytuj"));
        fireEvent.click(await screen.findByLabelText("Jeden przelew (pokazuj na pulpicie)"));
        fireEvent.click(screen.getByRole("button", {name: "Zapisz"}));

        await waitFor(() => expect(fetch).toHaveBeenCalledWith("/budget/plannedExpenses/3", expect.any(Object)));
        const [, request] = fetch.mock.calls.find(([url]) => url === "/budget/plannedExpenses/3");
        expect(request.method).toBe("PUT");
        expect(JSON.parse(request.body)).toEqual({id: 3, planId: 7, amount: 400, name: "Jedzenie na mieście", dueDate: null, paid: false, singlePayment: false});
    });
});
