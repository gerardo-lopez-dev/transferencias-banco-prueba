import { Card, CardContent } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import { formatDateTime } from "../../shared/dates";
import { ErrorAlert } from "../transfers/parts";
import { useNotifications } from "./api";

export function NotificationsPage() {
  const notifications = useNotifications();

  let body;
  if (notifications.isPending) {
    body = (
      <div className="space-y-2" aria-busy="true" aria-label="Cargando avisos">
        {[0, 1, 2].map((i) => (
          <Skeleton
            key={i}
            data-testid="notification-skeleton"
            className="h-14 w-full"
          />
        ))}
      </div>
    );
  } else if (notifications.isError) {
    body = <ErrorAlert error={notifications.error} />;
  } else if (notifications.data.length === 0) {
    body = <p className="text-muted-foreground">No tenés avisos.</p>;
  } else {
    body = (
      <ul className="space-y-2">
        {notifications.data.map((n) => (
          <li key={n.id} data-testid="notification-item">
            <Card>
              <CardContent className="space-y-1 py-3">
                <p className="text-xs text-muted-foreground">
                  {formatDateTime(n.createdAt)}
                </p>
                <p>{n.message}</p>
              </CardContent>
            </Card>
          </li>
        ))}
      </ul>
    );
  }

  return (
    <section className="space-y-4">
      <h2 className="text-2xl font-semibold text-primary">Avisos</h2>
      {body}
    </section>
  );
}
