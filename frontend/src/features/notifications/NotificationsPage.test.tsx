import { screen } from "@testing-library/react";
import { http, HttpResponse } from "msw";
import { describe, expect, it } from "vitest";
import { problem, url } from "../../test/handlers";
import { renderWithProviders } from "../../test/renderWithProviders";
import { server } from "../../test/server";
import { NotificationsPage } from "./NotificationsPage";

const text = (el: HTMLElement) => (el.textContent ?? "").replace(/ /g, " ");

describe("NotificationsPage", () => {
  it("lists the notices with their date in Paraguay time and the message", async () => {
    server.use(
      http.get(url("/api/v1/notifications"), () =>
        HttpResponse.json([
          {
            id: "n1",
            message: "Recibiste PYG 1.500.000 de ****1234.",
            createdAt: "2026-11-17T15:30:00Z",
          },
          {
            id: "n2",
            message: "Enviaste PYG 10.000 a ****4321.",
            createdAt: "2026-11-16T12:00:00Z",
          },
        ]),
      ),
    );
    renderWithProviders(<NotificationsPage />);

    expect(
      await screen.findByRole("heading", { name: "Avisos" }),
    ).toBeInTheDocument();
    const items = await screen.findAllByTestId("notification-item");
    expect(items).toHaveLength(2);
    expect(text(items[0]!)).toContain("Recibiste PYG 1.500.000 de ****1234.");
    expect(text(items[0]!)).toContain("12:30"); // 15:30Z is 12:30 in Paraguay
    expect(text(items[1]!)).toContain("Enviaste PYG 10.000 a ****4321.");
  });

  it("asks for the latest 20 notices", async () => {
    let seen = "";
    server.use(
      http.get(url("/api/v1/notifications"), ({ request }) => {
        seen = new URL(request.url).search;
        return HttpResponse.json([]);
      }),
    );
    renderWithProviders(<NotificationsPage />);
    await screen.findByText("No tenés avisos.");
    expect(seen).toBe("?size=20");
  });

  it("shows the empty message", async () => {
    server.use(
      http.get(url("/api/v1/notifications"), () => HttpResponse.json([])),
    );
    renderWithProviders(<NotificationsPage />);
    expect(await screen.findByText("No tenés avisos.")).toBeInTheDocument();
  });

  it("shows the error with its correlation id", async () => {
    server.use(
      http.get(url("/api/v1/notifications"), () =>
        problem(500, "INTERNAL_ERROR", "Error interno"),
      ),
    );
    renderWithProviders(<NotificationsPage />);
    expect(
      await screen.findByText(
        /Código de seguimiento: test-correlation-id/,
        {},
        { timeout: 4000 },
      ),
    ).toBeInTheDocument();
  });
});
