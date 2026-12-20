import http from "k6/http";
import { check, sleep } from "k6";

export const options = {
  stages: [
    { duration: "15s", target: 10 },
    { duration: "30s", target: 25 },
    { duration: "15s", target: 0 },
  ],
  thresholds: {
    http_req_failed: ["rate<0.05"],
    http_req_duration: ["p(95)<3000"],
  },
};

const BASE_URL = __ENV.GATEWAY_URL || "http://localhost:8080";

export function setup() {
  const wsRes = http.post(
    `${BASE_URL}/api/v1/workspaces`,
    JSON.stringify({ name: "k6-loadtest-workspace" }),
    { headers: { "Content-Type": "application/json" } }
  );
  check(wsRes, { "workspace created (201)": (r) => r.status === 201 });
  const workspaceId = wsRes.json("id");

  const convRes = http.post(
    `${BASE_URL}/api/v1/workspaces/${workspaceId}/conversations`,
    JSON.stringify({ title: "k6-loadtest-chat" }),
    { headers: { "Content-Type": "application/json" } }
  );
  check(convRes, { "conversation created (201)": (r) => r.status === 201 });
  const conversationId = convRes.json("id");

  return { workspaceId, conversationId };
}

export default function (data) {
  const listRes = http.get(
    `${BASE_URL}/api/v1/workspaces/${data.workspaceId}/documents`
  );
  check(listRes, {
    "list documents ok or rate-limited": (r) => r.status === 200 || r.status === 429,
  });

  const chatRes = http.post(
    `${BASE_URL}/api/v1/conversations/${data.conversationId}/messages`,
    JSON.stringify({ question: "Summarize key Kafka concepts in this workspace" }),
    { headers: { "Content-Type": "application/json" } }
  );
  check(chatRes, {
    "chat ok or rate-limited": (r) => r.status === 200 || r.status === 429,
  });

  sleep(0.5);
}
