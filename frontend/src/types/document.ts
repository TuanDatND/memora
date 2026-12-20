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
  chunkCount?: number;
  errorMessage?: string;
  createdAt: string;
  updatedAt?: string;
}

export interface UploadUrlRequest {
  fileName: string;
  contentType: string;
  sizeBytes: number;
}

export interface UploadUrlResponse {
  documentId: string;
  uploadUrl: string;
  expiresAt?: string;
}
