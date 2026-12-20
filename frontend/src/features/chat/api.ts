import { apiRequest } from "@/lib/api-client";
import type {
  AskQuestionRequest,
  AskQuestionResponse,
  ChatMessage,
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
