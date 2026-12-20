export interface Citation {
  chunkId: string;
  documentId: string;
  fileName: string;
  pageNumber?: number;
  snippet: string;
  score?: number;
}

export interface ChatMessage {
  id: string;
  role: "USER" | "ASSISTANT";
  content: string;
  citations?: Citation[];
  cacheHit?: boolean;
  latencyMs?: number;
  createdAt: string;
}

export interface Conversation {
  id: string;
  workspaceId: string;
  title: string;
  createdAt: string;
  updatedAt?: string;
}
