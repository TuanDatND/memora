export type DocumentStatus =
  | "UPLOADING"
  | "PENDING"
  | "INDEXING"
  | "READY"
  | "FAILED"
  | "DELETING"
  | "DELETED";

export interface DocumentItem {
  id: string;
  workspaceId: string;
  fileName: string;
  contentType: string;
  sizeBytes: number;
  status: DocumentStatus;
  chunkCount: number;
  embeddingModel: string | null;
  errorMessage: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface CreateUploadUrlRequest {
  fileName: string;
  contentType: string;
  sizeBytes: number;
}

export interface CreateUploadUrlResponse {
  documentId: string;
  storageKey: string;
  uploadUrl: string;
  expiresInSeconds: number;
}

export interface DocumentViewUrlResponse {
  documentId: string;
  fileName: string;
  contentType: string;
  viewUrl: string;
  expiresInSeconds: number;
}
