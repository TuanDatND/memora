import { apiRequest, getApiBaseUrl, getAuthToken } from "@/lib/api-client";
import type {
  AskQuestionRequest,
  AskQuestionResponse,
  ChatMessage,
  Citation,
  Conversation,
  CreateConversationRequest,
} from "@/types/chat";

export function listConversations(workspaceId: string): Promise<Conversation[]> {
  return apiRequest<Conversation[]>({
    method: "GET",
    url: `/api/v1/workspaces/${workspaceId}/conversations`,
  });
}

export function createConversation(
  workspaceId: string,
  payload: CreateConversationRequest
): Promise<Conversation> {
  return apiRequest<Conversation>({
    method: "POST",
    url: `/api/v1/workspaces/${workspaceId}/conversations`,
    data: payload,
  });
}

export function listMessages(conversationId: string): Promise<ChatMessage[]> {
  return apiRequest<ChatMessage[]>({
    method: "GET",
    url: `/api/v1/conversations/${conversationId}/messages`,
  });
}

export function askQuestion(
  conversationId: string,
  payload: AskQuestionRequest,
  idempotencyKey?: string
): Promise<AskQuestionResponse> {
  return apiRequest<AskQuestionResponse>({
    method: "POST",
    url: `/api/v1/conversations/${conversationId}/messages`,
    data: payload,
    headers: idempotencyKey
      ? { "X-Idempotency-Key": idempotencyKey }
      : undefined,
    timeout: 90_000,
  });
}

export interface StreamQuestionHandlers {
  onCitations?: (citations: Citation[]) => void;
  onDelta?: (chunk: string) => void;
  onDone?: (response: AskQuestionResponse) => void;
  onError?: (message: string) => void;
}

export async function askQuestionStream(
  conversationId: string,
  payload: AskQuestionRequest,
  handlers: StreamQuestionHandlers,
  idempotencyKey?: string,
  signal?: AbortSignal
): Promise<void> {
  const baseUrl = getApiBaseUrl();
  const token = getAuthToken();
  const headers: Record<string, string> = {
    "Content-Type": "application/json",
    Accept: "text/event-stream",
  };
  if (token) {
    headers.Authorization = `Bearer ${token}`;
  }
  if (idempotencyKey) {
    headers["X-Idempotency-Key"] = idempotencyKey;
  }

  const response = await fetch(
    `${baseUrl}/api/v1/conversations/${conversationId}/messages/stream`,
    {
      method: "POST",
      headers,
      body: JSON.stringify(payload),
      signal,
    }
  );

  if (!response.ok) {
    const text = await response.text().catch(() => "");
    throw new Error(text || `Streaming request failed (${response.status})`);
  }

  if (!response.body) {
    throw new Error("Streaming response body is empty");
  }

  const reader = response.body.getReader();
  const decoder = new TextDecoder("utf-8");
  let buffer = "";

  const processBlock = (rawBlock: string) => {
    const lines = rawBlock.split(/\r?\n/);
    let eventName = "message";
    const dataLines: string[] = [];

    for (const line of lines) {
      if (line.startsWith("event:")) {
        eventName = line.slice(6).trim();
      } else if (line.startsWith("data:")) {
        dataLines.push(line.slice(5).trim());
      }
    }

    if (dataLines.length === 0) return;
    const rawData = dataLines.join("\n");

    if (eventName === "citations") {
      handlers.onCitations?.(JSON.parse(rawData) as Citation[]);
    } else if (eventName === "delta") {
      const parsed = JSON.parse(rawData) as { content?: string };
      if (parsed.content) {
        handlers.onDelta?.(parsed.content);
      }
    } else if (eventName === "done") {
      handlers.onDone?.(JSON.parse(rawData) as AskQuestionResponse);
    } else if (eventName === "error") {
      const parsed = JSON.parse(rawData) as { message?: string };
      handlers.onError?.(parsed.message ?? "Streaming error");
    }
  };

  while (true) {
    const { done, value } = await reader.read();
    if (done) break;
    buffer += decoder.decode(value, { stream: true });

    let boundaryIdx = buffer.search(/\r?\n\r?\n/);
    while (boundaryIdx !== -1) {
      const rawBlock = buffer.slice(0, boundaryIdx);
      const separatorMatch = buffer.slice(boundaryIdx).match(/^\r?\n\r?\n/);
      buffer = buffer.slice(boundaryIdx + (separatorMatch?.[0].length ?? 2));
      if (rawBlock.trim()) {
        processBlock(rawBlock);
      }
      boundaryIdx = buffer.search(/\r?\n\r?\n/);
    }
  }

  if (buffer.trim()) {
    processBlock(buffer);
  }
}
