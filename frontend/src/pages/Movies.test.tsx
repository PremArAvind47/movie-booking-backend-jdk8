import { screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { vi } from "vitest";
import * as api from "../api";
import { renderApp } from "../test-utils";
import Movies from "./Movies";

vi.mock("../api", async (original) => ({
  ...(await original<typeof import("../api")>()),
  getMovies: vi.fn(),
  createBooking: vi.fn(),
}));

const movies = [{ id: 1, title: "Avengers", price: 250, freeSeats: 42 }];

function logIn() {
  sessionStorage.setItem("cinema.session", JSON.stringify({ token: "t", username: "user", roles: ["ROLE_USER"] }));
}

beforeEach(() => {
  sessionStorage.clear();
  vi.mocked(api.getMovies).mockResolvedValue(movies);
});

describe("Movies page", () => {
  it("shows the movies and no booking form when not logged in", async () => {
    renderApp(<Movies />);
    expect(await screen.findByText("Avengers")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Book" })).not.toBeInTheDocument();
  });

  it("shows an error and a retry button when the server is down", async () => {
    vi.mocked(api.getMovies).mockRejectedValue({ status: 0, code: "NETWORK", message: "Cannot reach the server." });
    renderApp(<Movies />);
    expect(await screen.findByText("Cannot reach the server.")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Try again" })).toBeInTheDocument();
  });

  it("books seats and shows the result", async () => {
    logIn();
    vi.mocked(api.createBooking).mockResolvedValue({
      id: "b-1", customerId: "user", movieId: 1, movieTitle: "Avengers", seats: 2, amount: 500,
      status: "CONFIRMED", reason: null, createdAt: "2026-12-08T10:00:00Z",
    });
    renderApp(<Movies />);
    const input = await screen.findByLabelText("Seats for Avengers");
    await userEvent.clear(input);
    await userEvent.type(input, "2");
    await userEvent.click(screen.getByRole("button", { name: "Book" }));
    expect(await screen.findByText(/CONFIRMED: 2 seat\(s\), 500 rupees/)).toBeInTheDocument();
    expect(api.createBooking).toHaveBeenCalledWith(1, 2);
  });

  it("does not call the server when seats are more than 6", async () => {
    logIn();
    renderApp(<Movies />);
    const input = await screen.findByLabelText("Seats for Avengers");
    await userEvent.clear(input);
    await userEvent.type(input, "9");
    await userEvent.click(screen.getByRole("button", { name: "Book" }));
    expect(await screen.findByText("At most 6 seats")).toBeInTheDocument();
    expect(api.createBooking).not.toHaveBeenCalled();
  });

  it("shows the server error code when seats are not enough", async () => {
    logIn();
    vi.mocked(api.createBooking).mockRejectedValue({ status: 409, code: "NOT_ENOUGH_SEATS", message: "Not enough seats" });
    renderApp(<Movies />);
    await userEvent.click(await screen.findByRole("button", { name: "Book" }));
    expect(await screen.findByText("Not enough seats (NOT_ENOUGH_SEATS)")).toBeInTheDocument();
  });
});
