import { useCallback, useState } from "react";
import type { FormEvent } from "react";
import { useNavigate } from "react-router-dom";
import { ErrorNotice, Loading, Modal } from "../components/ui";
import { api, ApiError } from "../lib/api";
import { dateTimeLabel } from "../lib/format";
import { useResource } from "../lib/hooks";
import { ReauthenticationModal } from "./AccountMethodsPanel";
import type { Methods } from "./AccountMethodsPanel";
import PrivacyConsentFields from "./PrivacyConsentFields";
import { readConsent, type PrivacyNotice } from "../lib/privacy";

export interface DeletionRequest {
  id: string;
  requestedAt: string;
  resolution: "COMPLETED" | "DECLINED" | null;
  response: string | null;
}

interface PrivacyStatus {
  notice: PrivacyNotice;
  consent: { version: string; photosAllowed: boolean; videosAllowed: boolean; at: string } | null;
  deletionRequests: DeletionRequest[];
}
type Action = "export" | "withdrawals" | "deletion-requests";

export default function FamilyPrivacyPanel({ child }: { child: string }) {
  const navigate = useNavigate();
  const endpoint = `/family/children/${child}/privacy`;
  const resource = useResource(useCallback((signal) => api.get<PrivacyStatus>(endpoint, signal), [endpoint]));
  const [error, setError] = useState<unknown>(null);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState("");
  const [editing, setEditing] = useState(false);
  const [confirmation, setConfirmation] = useState<Action | null>(null);
  const [challenge, setChallenge] = useState<{ methods: Methods; action: Action } | null>(null);

  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!resource.data) return;
    const consent = readConsent(new FormData(event.currentTarget), resource.data.notice);
    setBusy(true);
    setError(null);
    try {
      await api.put(`${endpoint}/consent`, consent);
      setEditing(false);
      setMessage("Đã lưu lựa chọn về dữ liệu của bé.");
      resource.reload();
    } catch (failure) {
      setError(failure);
    } finally {
      setBusy(false);
    }
  }

  async function run(action: Action) {
    setConfirmation(null);
    setBusy(true);
    setError(null);
    setMessage("");
    try {
      const result = await api.post<unknown>(`${endpoint}/${action}`, {});
      if (action === "export") {
        const url = URL.createObjectURL(new Blob([JSON.stringify(result, null, 2)], { type: "application/json" }));
        const download = document.createElement("a");
        download.href = url;
        download.download = `ho-so-hoc-tap-${child}.json`;
        download.click();
        window.setTimeout(() => URL.revokeObjectURL(url), 1000);
        setMessage("Đã chuẩn bị bản tải hồ sơ học tập.");
      } else if (action === "withdrawals") {
        navigate("/family", { replace: true });
      } else {
        setMessage("Đã gửi yêu cầu xóa đến giáo viên.");
        resource.reload();
      }
    } catch (failure) {
      if (failure instanceof ApiError && failure.code === "REAUTHENTICATION_REQUIRED") {
        try {
          setChallenge({ methods: await api.get<Methods>("/auth/methods"), action });
        } catch (challengeFailure) {
          setError(challengeFailure);
        }
      } else {
        setError(failure);
      }
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className="panel details-panel" aria-label="Quyền riêng tư của bé">
      <h2>Quyền riêng tư của bé</h2>
      <ErrorNotice error={resource.error} retry={resource.reload} />
      <ErrorNotice error={error} />
      {message && <p className="info-notice" role="status">{message}</p>}
      {resource.loading && !resource.data && <Loading />}
      {resource.data && <>
        <p className="muted">
          {resource.data.consent
            ? `Bạn đã xác nhận thông báo phiên bản ${resource.data.consent.version}. Ảnh ${resource.data.consent.photosAllowed ? "được phép" : "chưa được phép"}, video ${resource.data.consent.videosAllowed ? "được phép" : "chưa được phép"}.`
            : "Hồ sơ chưa có bản ghi đồng ý. Hãy đọc thông báo và xác nhận lựa chọn của gia đình."}
        </p>
        <div className="row-actions">
          <button type="button" className="button button-ghost" disabled={busy} onClick={() => setEditing(!editing)}>
            {editing ? "Đóng thông báo" : "Xem và cập nhật lựa chọn"}
          </button>
          <button type="button" className="button button-ghost" disabled={busy} onClick={() => void run("export")}>
            Tải hồ sơ học tập (JSON)
          </button>
          <button type="button" className="button button-ghost" disabled={busy || resource.data.deletionRequests.some((item) => item.resolution === null)}
            onClick={() => setConfirmation("deletion-requests")}>
            Yêu cầu xóa dữ liệu
          </button>
          <button type="button" className="button button-ghost" disabled={busy} onClick={() => setConfirmation("withdrawals")}>
            Rút lại đồng ý
          </button>
        </div>
        {editing && <form onSubmit={save}>
          <PrivacyConsentFields notice={resource.data.notice} choices={resource.data.consent} />
          <button className="button button-primary" disabled={busy}>Lưu lựa chọn</button>
        </form>}
        {resource.data.deletionRequests.map((item) => (
          <p className="muted" key={item.id}>
            Yêu cầu ngày {dateTimeLabel(item.requestedAt)} · {item.response || "Đang chờ giáo viên xử lý"}
          </p>
        ))}
      </>}
      {confirmation && <Modal
        title={confirmation === "withdrawals" ? "Rút lại đồng ý?" : "Gửi yêu cầu xóa dữ liệu?"}
        onClose={() => setConfirmation(null)}>
        <p>{confirmation === "withdrawals"
          ? "Tài khoản này sẽ mất quyền truy cập hồ sơ của bé. Nếu muốn yêu cầu xóa dữ liệu, hãy gửi yêu cầu trước khi rút lại."
          : "Giáo viên sẽ nhận yêu cầu và phản hồi sau khi xem xét hồ sơ."}</p>
        <button type="button" className="button button-primary" onClick={() => void run(confirmation)}>Xác nhận</button>
      </Modal>}
      {challenge && <ReauthenticationModal methods={challenge.methods} onClose={() => setChallenge(null)}
        description="Xác thực lại để tải hồ sơ hoặc rút đồng ý. Nếu xác thực bằng Google, hãy quay lại hồ sơ của bé sau khi hoàn tất."
        onVerified={() => {
          const action = challenge.action;
          setChallenge(null);
          void run(action);
        }} />}
    </section>
  );
}
