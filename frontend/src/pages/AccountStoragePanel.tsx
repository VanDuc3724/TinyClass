import { useCallback, useState } from "react";
import { Link, useSearchParams } from "react-router-dom";
import { Badge, ErrorNotice, Loading, Modal } from "../components/ui";
import { api } from "../lib/api";
import { bytes } from "../lib/files";
import type { StorageConnection } from "../lib/files";
import { useResource } from "../lib/hooks";

const driveResults: Record<string, string> = {
  connected: "Đã kết nối Google Drive.",
  cancelled: "Đã hủy kết nối Google Drive.",
  "invalid-state": "Phiên kết nối đã hết hạn. Cô bắt đầu lại từ mục Lưu trữ.",
  "wrong-account": "Cô chọn lại đúng tài khoản Google Drive đã dùng trước đó để xem các tệp cũ.",
  permission: "Google chưa cấp quyền lưu tệp. Cô thử kết nối và cấp quyền khi Google hỏi.",
  unavailable: "Chưa truy cập được Google Drive. Cô kiểm tra tài khoản và thư mục TinyClass rồi thử lại.",
  retry: "Thiết lập kho vừa thay đổi. Cô thử kết nối lại.",
};

export default function AccountStoragePanel() {
  const [params, setParams] = useSearchParams();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<unknown>(null);
  const [notice, setNotice] = useState("");
  const [confirmDisconnect, setConfirmDisconnect] = useState(false);
  const storage = useResource(
    useCallback(async (signal) => {
      const [connections, drive] = await Promise.all([
        api.get<StorageConnection[]>("/storage-connections", signal),
        api.get<{ enabled: boolean }>("/storage-connections/drive", signal),
      ]);
      return { connections, drive: drive.enabled };
    }, []),
  );
  const drive = storage.data?.connections.find((item) => item.provider === "GOOGLE_DRIVE");
  const callbackResult = driveResults[params.get("drive") || ""];

  async function change(path: string, message?: string) {
    setBusy(true);
    setNotice("");
    setError(null);
    try {
      if (message) {
        await api.post<boolean>(path, {});
        if (params.has("drive")) {
          const next = new URLSearchParams(params);
          next.delete("drive");
          setParams(next, { replace: true });
        }
        setNotice(message);
        setConfirmDisconnect(false);
        storage.reload();
      } else {
        const { authorizationUrl } = await api.post<{ authorizationUrl: string }>(path, {});
        window.location.assign(authorizationUrl);
      }
    } catch (failure) {
      setError(failure);
    } finally {
      setBusy(false);
    }
  }

  return (
    <section id="storage" className="panel details-panel account-storage">
      <h2>Lưu trữ</h2>
      <p className="muted">
        Nơi lưu video, ảnh và tài liệu dùng trong bài học.
      </p>
      {!confirmDisconnect && <ErrorNotice error={error || storage.error} retry={storage.error ? storage.reload : undefined} />}
      {(callbackResult || notice) && <p className="info-notice" role="status">{notice || callbackResult}</p>}
      {storage.loading && !storage.data ? (
        <Loading />
      ) : (
        storage.data?.connections.map((item) => (
          <div className="storage-setting" key={item.id}>
            <div>
              <strong>{item.displayName}</strong>
              <p className="muted">
                {item.isDefault ? "Kho mặc định" : ""}
                {item.isDefault && item.accountEmail ? " · " : ""}
                {item.accountEmail}
              </p>
            </div>
            <div className="form-actions">
              <Badge status={item.status} label={item.status === "ERROR" ? "Cần kết nối lại" : undefined} />
              {item.status === "CONNECTED" && !item.isDefault && (
                <button className="button button-ghost" disabled={busy} onClick={() => void change(
                  `/storage-connections/${item.id}/default`,
                  `Đã chọn ${item.displayName} cho tệp mới.`,
                )}>
                  Đặt làm kho mặc định
                </button>
              )}
            </div>
          </div>
        ))
      )}
      {storage.data && <p className="muted">
        Đã dùng {bytes(storage.data.connections[0]?.usedBytes || 0)} / {bytes(storage.data.connections[0]?.quotaBytes || 0)} ở cả hai kho.
        Kho mặc định áp dụng cho tệp mới, gồm bài nộp của gia đình.
      </p>}
      {storage.data?.drive ? (
        <div className="form-actions">
          {drive?.status === "CONNECTED" ? (
            <button className="button button-ghost" disabled={busy} onClick={() => setConfirmDisconnect(true)}>
              Ngắt kết nối Google Drive
            </button>
          ) : (
            <button className="button button-ghost" disabled={busy} onClick={() => void change("/storage-connections/drive/connect")}>
              {drive ? "Kết nối lại Google Drive" : "Kết nối Google Drive"}
            </button>
          )}
        </div>
      ) : storage.data && <p className="muted">Google Drive chưa được bật cho hệ thống này.</p>}
      <Link className="text-link" to="/teacher/files">
        Quản lý kho tài liệu →
      </Link>
      {confirmDisconnect && (
        <Modal title="Ngắt kết nối Google Drive" busy={busy} onClose={() => setConfirmDisconnect(false)}>
          <ErrorNotice error={error} />
          <p>Tệp vẫn ở Drive. Gia đình và cô sẽ tạm ngừng xem các tệp đó trong TinyClass cho đến khi cô kết nối lại đúng tài khoản.</p>
          {drive?.isDefault && <p>Bài nộp mới cần đợi cô kết nối lại hoặc chọn Máy chủ TinyClass làm kho mặc định.</p>}
          <div className="form-actions">
            <button className="button button-ghost" disabled={busy} onClick={() => setConfirmDisconnect(false)}>Hủy</button>
            <button className="button button-primary" disabled={busy} onClick={() => void change(
              "/storage-connections/drive/disconnect", "Đã ngắt kết nối Google Drive.",
            )}>Ngắt kết nối</button>
          </div>
        </Modal>
      )}
    </section>
  );
}
