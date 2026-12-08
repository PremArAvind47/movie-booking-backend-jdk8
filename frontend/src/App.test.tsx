import { screen } from "@testing-library/react";
import { vi } from "vitest";
import App from "./App";
import { renderApp } from "./test-utils";

vi.mock("./api", async (original) => ({ ...(await original<typeof import("./api")>()), getMovies: vi.fn().mockResolvedValue([]) }));

beforeEach(() => sessionStorage.clear());

describe("App routes", () => {
  it("sends a visitor from /bookings to the login page", async () => {
    renderApp(<App />, "/bookings");
    expect(await screen.findByRole("heading", { name: "Log in" })).toBeInTheDocument();
  });

  it("shows the Bookings page to a logged-in user and hides the admin button", async () => {
    sessionStorage.setItem("cinema.session", JSON.stringify({ token: "t", username: "user", roles: ["ROLE_USER"] }));
    renderApp(<App />, "/bookings");
    expect(await screen.findByRole("heading", { name: "Find my booking" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Load all bookings" })).not.toBeInTheDocument();
  });

  it("shows the admin button to an ADMIN", async () => {
    sessionStorage.setItem("cinema.session", JSON.stringify({ token: "t", username: "admin", roles: ["ROLE_ADMIN"] }));
    renderApp(<App />, "/bookings");
    expect(await screen.findByRole("button", { name: "Load all bookings" })).toBeInTheDocument();
  });
});
