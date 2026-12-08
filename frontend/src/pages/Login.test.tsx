import { screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { vi } from "vitest";
import * as api from "../api";
import { renderApp } from "../test-utils";
import Login from "./Login";

vi.mock("../api", async (original) => ({ ...(await original<typeof import("../api")>()), login: vi.fn() }));

beforeEach(() => sessionStorage.clear());

describe("Login page", () => {
  it("shows a message for empty fields and does not call the server", async () => {
    renderApp(<Login />);
    await userEvent.clear(screen.getByLabelText("Username"));
    await userEvent.clear(screen.getByLabelText("Password"));
    await userEvent.click(screen.getByRole("button", { name: "Log in" }));
    expect(await screen.findByText("Enter your username")).toBeInTheDocument();
    expect(screen.getByText("Enter your password")).toBeInTheDocument();
    expect(api.login).not.toHaveBeenCalled();
  });

  it("shows the server message when the password is wrong", async () => {
    vi.mocked(api.login).mockRejectedValue({ status: 401, code: "INVALID_CREDENTIALS", message: "Wrong username or password" });
    renderApp(<Login />);
    await userEvent.click(screen.getByRole("button", { name: "Log in" }));
    expect(await screen.findByText("Wrong username or password")).toBeInTheDocument();
  });

  it("saves the login when it works", async () => {
    vi.mocked(api.login).mockResolvedValue({ token: "t", username: "user", roles: ["ROLE_USER"] });
    renderApp(<Login />);
    await userEvent.click(screen.getByRole("button", { name: "Log in" }));
    await waitFor(() => expect(sessionStorage.getItem("cinema.session")).toContain('"username":"user"'));
  });
});
