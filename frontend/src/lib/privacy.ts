export interface PrivacyNotice {
  version: string;
  teacherName: string;
  teacherEmail: string;
  childConsentRequired: boolean | null;
}

export function readConsent(form: FormData, notice: PrivacyNotice) {
  return {
    noticeVersion: notice.version,
    representativeConsented: form.has("representativeConsented"),
    birthDate: form.get("consentBirthDate") || undefined,
    childConfirmed: form.has("childConfirmed"),
    photosAllowed: form.has("photosAllowed"),
    videosAllowed: form.has("videosAllowed"),
  };
}
