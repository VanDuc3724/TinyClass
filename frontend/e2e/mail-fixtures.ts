import { expect, type APIRequestContext } from "@playwright/test";

const mailbox = "http://127.0.0.1:18026";
const webOrigin = "http://127.0.0.1:5174";
const workerStartedAt = Date.now();
type Message = { ID: string; Created: string };

export async function testMailLink(request: APIRequestContext, recipient: string, path: string) {
  const query = encodeURIComponent(`to:${recipient}`);
  const linkPrefix = `${webOrigin}/${path}#`;
  let link = "";
  await expect.poll(async () => {
    const response = await request.get(`${mailbox}/api/v1/search?query=${query}`);
    if (!response.ok()) return false;
    const { messages } = await response.json() as { messages: Message[] };
    const newest = messages.find(message => Date.parse(message.Created) >= workerStartedAt);
    if (!newest) return false;
    const mail = await request.get(`${mailbox}/view/${encodeURIComponent(newest.ID)}.txt`);
    if (!mail.ok()) return false;
    link = (await mail.text()).split(/\s+/).find(word => word.startsWith(linkPrefix)) || "";
    return !!link;
  }).toBe(true);
  return link;
}
