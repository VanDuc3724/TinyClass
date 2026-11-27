import { useCallback, useState } from "react";
import { ErrorNotice, Loading } from "../components/ui";
import { api } from "../lib/api";
import { useResource } from "../lib/hooks";

interface Preferences {
  emailEnabled: boolean;
  emailAvailable: boolean;
}

const endpoint = "/family/notification-preferences";

export default function ParentNotificationPreferencesPanel() {
  const resource = useResource(
    useCallback((signal) => api.get<Preferences>(endpoint, signal), []),
  );
  const [saved, setSaved] = useState<Preferences | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<unknown>(null);
  const preferences = saved ?? resource.data;

  async function update(emailEnabled: boolean) {
    setBusy(true);
    setError(null);
    try {
      setSaved(await api.put<Preferences>(endpoint, { emailEnabled }));
    } catch (failure) {
      setError(failure);
    } finally {
      setBusy(false);
    }
  }

  return (
    <section id="notification-email" className="panel details-panel">
      <h2>Thông báo qua email</h2>
      <p className="muted">
        Nhận email khi có bài tập mới, phản hồi của giáo viên hoặc phiếu thu mới.
      </p>
      {resource.loading && !preferences && <Loading />}
      <ErrorNotice error={resource.error} retry={resource.reload} />
      <ErrorNotice error={error} />
      {preferences && (
        <>
          <label className="checkbox-field">
            <input
              type="checkbox"
              checked={preferences.emailEnabled}
              disabled={busy || (!preferences.emailAvailable && !preferences.emailEnabled)}
              onChange={(event) => void update(event.target.checked)}
            />
            <span>Nhận thông báo qua email</span>
          </label>
          {!preferences.emailAvailable && <p className="muted">Gửi email hiện chưa khả dụng.</p>}
        </>
      )}
      {saved && !busy && !error && <p role="status">Đã lưu tùy chọn nhận email.</p>}
    </section>
  );
}
