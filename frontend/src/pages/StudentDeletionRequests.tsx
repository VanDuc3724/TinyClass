import { useCallback, useState } from "react";
import type { FormEvent } from "react";
import { ErrorNotice, Field, Modal } from "../components/ui";
import { api } from "../lib/api";
import { dateTimeLabel } from "../lib/format";
import { useResource } from "../lib/hooks";
import type { DeletionRequest } from "./FamilyPrivacyPanel";

export default function StudentDeletionRequests({ child }: { child: string }) {
  const endpoint = `/students/${child}/privacy/deletion-requests`;
  const resource = useResource(useCallback((signal) => api.get<DeletionRequest[]>(endpoint, signal), [endpoint]));
  const [selected, setSelected] = useState<DeletionRequest | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<unknown>(null);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!selected) return;
    const fields = new FormData(event.currentTarget);
    setError(null);
    setBusy(true);
    try {
      await api.post(`${endpoint}/${selected.id}/resolution`, {
        resolution: fields.get("resolution"),
        response: fields.get("response"),
      });
      setSelected(null);
      resource.reload();
    } catch (failure) {
      setError(failure);
    } finally {
      setBusy(false);
    }
  }

  if (!resource.data?.length && !resource.error) return null;
  return (
    <section className="panel details-panel" aria-label="Yêu cầu xóa dữ liệu">
      <h2>Yêu cầu xóa dữ liệu</h2>
      <ErrorNotice error={resource.error} retry={resource.reload} />
      {resource.data?.map((item) => (
        <div className="storage-setting" key={item.id}>
          <p>{dateTimeLabel(item.requestedAt)} · {item.response || "Đang chờ xử lý"}</p>
          {item.resolution === null && <button type="button" className="button button-ghost" onClick={() => setSelected(item)}>
            Ghi kết quả xử lý
          </button>}
        </div>
      ))}
      {selected && <Modal title="Ghi kết quả xử lý yêu cầu xóa" onClose={() => setSelected(null)} busy={busy}>
        <p className="muted">Chỉ ghi đã xử lý sau khi hoàn thành việc xóa hoặc khử nhận dạng cần thiết.</p>
        <ErrorNotice error={error} />
        <form onSubmit={submit}>
          <Field label="Kết quả">
            <select name="resolution" required>
              <option value="">Chọn kết quả</option>
              <option value="COMPLETED">Đã xử lý</option>
              <option value="DECLINED">Từ chối yêu cầu</option>
            </select>
          </Field>
          <Field label="Phản hồi cho phụ huynh">
            <textarea name="response" required maxLength={1000} />
          </Field>
          <button className="button button-primary" disabled={busy}>Lưu phản hồi</button>
        </form>
      </Modal>}
    </section>
  );
}
