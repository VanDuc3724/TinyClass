import { useEffect, useRef, useState } from "react";

const FORMATS = [
  { mime: "audio/mp4;codecs=mp4a.40.2", extension: "m4a" },
  { mime: "audio/webm;codecs=opus", extension: "weba" },
  { mime: "audio/mp4", extension: "m4a" },
  { mime: "audio/webm", extension: "weba" },
  { mime: "audio/ogg;codecs=opus", extension: "ogg" },
] as const;
const recordingLimit = 20 * 1024 * 1024;
const timeLimit = 10 * 60 * 1000;

type Recording = { recorder: MediaRecorder; stream: MediaStream; timer: number };
type Status = "idle" | "requesting" | "recording" | "finishing";

function release({ recorder, stream, timer }: Recording) {
  window.clearTimeout(timer);
  recorder.ondataavailable = null;
  recorder.onerror = null;
  recorder.onstop = null;
  if (recorder.state !== "inactive") recorder.stop();
  stream.getTracks().forEach((track) => track.stop());
}

export function useSubmissionRecorder(
  onRecorded: (file: File) => void,
  onError: (failure: Error | null) => void,
) {
  const [status, setStatus] = useState<Status>("idle");
  const request = useRef<symbol | null>(null);
  const recording = useRef<Recording | null>(null);
  const available =
    typeof MediaRecorder !== "undefined" &&
    !!navigator.mediaDevices?.getUserMedia &&
    FORMATS.some(({ mime }) => MediaRecorder.isTypeSupported(mime));

  useEffect(() => () => {
    request.current = null;
    if (recording.current) release(recording.current);
    recording.current = null;
  }, []);

  function clear() {
    request.current = null;
    const session = recording.current;
    recording.current = null;
    if (session) release(session);
    setStatus("idle");
  }

  function stop() {
    const recorder = recording.current?.recorder;
    if (recorder?.state === "recording") {
      setStatus("finishing");
      recorder.stop();
    }
  }

  async function start() {
    if (!available || request.current || recording.current) return;
    const pending = Symbol();
    request.current = pending;
    setStatus("requesting");
    onError(null);
    let stream: MediaStream | undefined;
    try {
      stream = await navigator.mediaDevices.getUserMedia({ audio: true });
      if (request.current !== pending) {
        stream.getTracks().forEach((track) => track.stop());
        return;
      }
      const format = FORMATS.find(({ mime }) => MediaRecorder.isTypeSupported(mime));
      if (!format) throw new Error("Trình duyệt không có định dạng ghi âm phù hợp.");
      const recorder = new MediaRecorder(stream, { mimeType: format.mime, audioBitsPerSecond: 96_000 });
      const chunks: Blob[] = [];
      let size = 0;
      recorder.ondataavailable = ({ data }) => {
        if (data.size === 0) return;
        size += data.size;
        if (size > recordingLimit) {
          clear();
          onError(new Error("Bản ghi vượt quá 20 MB. Hãy ghi một đoạn ngắn hơn."));
          return;
        }
        chunks.push(data);
      };
      recorder.onerror = () => {
        clear();
        onError(new Error("Ghi âm bị gián đoạn. Hãy thử lại hoặc chọn tệp âm thanh."));
      };
      recorder.onstop = () => {
        clear();
        if (chunks.length === 0) {
          onError(new Error("Bản ghi chưa có âm thanh. Hãy thử lại."));
          return;
        }
        const name = `ghi-am-${Date.now()}.${format.extension}`;
        onRecorded(new File(chunks, name, { type: format.mime.split(";")[0] }));
      };
      recorder.start(1000);
      recording.current = { recorder, stream, timer: window.setTimeout(stop, timeLimit) };
      request.current = null;
      setStatus("recording");
    } catch {
      stream?.getTracks().forEach((track) => track.stop());
      if (request.current !== pending) return;
      clear();
      onError(new Error("Không mở được micrô. Hãy kiểm tra quyền micrô hoặc chọn tệp âm thanh."));
    }
  }

  return { available, status, start, stop, cancel: clear };
}
