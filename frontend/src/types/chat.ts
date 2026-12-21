export interface Citation {
  index: number;
  documentId: string;
  fileName: string;
  pageNumber: number | null;
  snippet: string;
  content?: string | null;
}

export type MessageRole = "USER" | "ASSISTANT";

export interface ChatMessage {
  id: string;
  role: MessageRole;
  content: string;
  citations: Citation[];
  modelUsed: string | null;
  cacheHit?: boolean;
  latencyMs: number | null;
  createdAt: string;
}

export interface Conversation {
  id: string;
  workspaceId: string;
  ownerId: string;
  title: string;
  createdAt: string;
  updatedAt: string;
}

export interface CreateConversationRequest {
  title: string;
}

export interface AskQuestionRequest {
  question: string;
}

export interface AskQuestionResponse {
  messageId: string;
  answer: string;
  citations: Citation[];
  modelUsed: string | null;
  cacheHit: boolean;
  latencyMs: number;
}
