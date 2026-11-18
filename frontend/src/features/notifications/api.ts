import { useQuery } from "@tanstack/react-query";
import { api, type Notification } from "../../api/client";

export type { Notification };

export const NOTIFICATIONS_KEY = ["notifications"] as const;
export const NOTIFICATIONS_SIZE = 20;

/** GET /api/v1/notifications: the latest notices of the customer, newest first. */
export function listNotifications(
  signal?: AbortSignal,
): Promise<Notification[]> {
  return api.get<Notification[]>(
    `/api/v1/notifications?size=${NOTIFICATIONS_SIZE}`,
    signal ? { signal } : undefined,
  );
}

export function useNotifications() {
  return useQuery({
    queryKey: NOTIFICATIONS_KEY,
    queryFn: ({ signal }) => listNotifications(signal),
    // The notice is born asynchronously (outbox relay): look again every time the screen opens.
    refetchOnMount: "always",
  });
}
