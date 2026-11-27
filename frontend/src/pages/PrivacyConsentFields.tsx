import { useState } from "react";
import { Field } from "../components/ui";
import type { PrivacyNotice } from "../lib/privacy";

const vietnamDate = new Intl.DateTimeFormat("sv-SE", {
  timeZone: "Asia/Ho_Chi_Minh",
  year: "numeric",
  month: "2-digit",
  day: "2-digit",
});

function sevenOrOlder(birthDate: string, today: string) {
  if (!birthDate) return false;
  const [year, month, day] = birthDate.split("-").map(Number);
  const maxDay = new Date(Date.UTC(year + 7, month, 0)).getUTCDate();
  const anniversary = `${year + 7}-${String(month).padStart(2, "0")}-${String(Math.min(day, maxDay)).padStart(2, "0")}`;
  return today >= anniversary;
}

export default function PrivacyConsentFields({ notice, choices }: {
  notice: PrivacyNotice;
  choices?: { photosAllowed: boolean; videosAllowed: boolean } | null;
}) {
  const [birthDate, setBirthDate] = useState("");
  const [today] = useState(() => vietnamDate.format(new Date()));
  const needsChild = notice.childConsentRequired ?? sevenOrOlder(birthDate, today);
  return (
    <fieldset>
      <legend>Dữ liệu cá nhân của bé</legend>
      <p className="muted">
        {notice.teacherName} sử dụng hồ sơ, bài nộp và kết quả học tập của bé để
        quản lý lớp, giao bài và phản hồi. TinyClass cấp quyền theo tài khoản và lưu
        tệp trong kho do giáo viên chọn. Liên hệ {notice.teacherEmail} để hỏi về dữ liệu.
      </p>
      <p className="muted">
        Thời hạn lưu hồ sơ học tập dự kiến là 12 tháng kể từ ngày bé rời lớp cuối cùng.
        Bạn có thể đổi lựa chọn, tải hồ sơ học tập, rút đồng ý hoặc gửi yêu cầu xóa
        trong trang hồ sơ bé. Thông báo phiên bản {notice.version}.
      </p>
      {notice.childConsentRequired === null && (
        <Field label="Xác nhận ngày sinh của bé">
          <input type="date" name="consentBirthDate" required max={today}
            value={birthDate} onChange={(event) => setBirthDate(event.target.value)} />
        </Field>
      )}
      <label className="checkbox-field">
        <input type="checkbox" name="representativeConsented" required />
        Tôi là người đại diện theo pháp luật của bé và đồng ý xử lý dữ liệu học tập như mô tả.
      </label>
      {needsChild && (
        <label className="checkbox-field">
          <input type="checkbox" name="childConfirmed" required />
          Bé đã được giải thích, đã hiểu và đồng ý.
        </label>
      )}
      <label className="checkbox-field">
        <input type="checkbox" name="photosAllowed" defaultChecked={choices?.photosAllowed} />
        Tôi đồng ý dùng ảnh có bé trong hồ sơ hoặc hoạt động học tập.
      </label>
      <label className="checkbox-field">
        <input type="checkbox" name="videosAllowed" defaultChecked={choices?.videosAllowed} />
        Tôi đồng ý dùng video có bé trong hoạt động học tập.
      </label>
    </fieldset>
  );
}
