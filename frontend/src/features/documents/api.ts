import { apiRequest, uploadToPresignedUrl } from "@/lib/api-client";
import type {
  CreateUploadUrlRequest,
  CreateUploadUrlResponse,
  DocumentItem,
  DocumentViewUrlResponse,
} from "@/types/document";

function resolveContentType(file: File): string {
  if (file.type) return file.type;
  const lower = file.name.toLowerCase();
  if (lower.endsWith(".pdf")) return "application/pdf";
  if (lower.endsWith(".md") || lower.endsWith(".markdown")) return "text/markdown";
  if (lower.endsWith(".txt")) return "text/plain";
  return "application/octet-stream";
}

export function listDocuments(workspaceId: string): Promise<DocumentItem[]> {
  return apiRequest<DocumentItem[]>({
    method: "GET",
    url: `/api/v1/workspaces/${workspaceId}/documents`,
  });
}

export function requestUploadUrl(
  workspaceId: string,
  payload: CreateUploadUrlRequest
): Promise<CreateUploadUrlResponse> {
  return apiRequest<CreateUploadUrlResponse>({
    method: "POST",
    url: `/api/v1/workspaces/${workspaceId}/documents/upload-url`,
    data: payload,
  });
}

export function confirmUpload(
  workspaceId: string,
  documentId: string
): Promise<DocumentItem> {
  return apiRequest<DocumentItem>({
    method: "POST",
    url: `/api/v1/workspaces/${workspaceId}/documents/${documentId}/confirm`,
  });
}

export function deleteDocument(
  workspaceId: string,
  documentId: string
): Promise<void> {
  return apiRequest<void>({
    method: "DELETE",
    url: `/api/v1/workspaces/${workspaceId}/documents/${documentId}`,
  });
}

export function getDocumentViewUrl(
  workspaceId: string,
  documentId: string
): Promise<DocumentViewUrlResponse> {
  return apiRequest<DocumentViewUrlResponse>({
    method: "GET",
    url: `/api/v1/workspaces/${workspaceId}/documents/${documentId}/view-url`,
  });
}

/**
 * Full 3-step upload flow:
 * 1. Request MinIO presigned PUT URL from knowledge-api
 * 2. PUT raw file directly to MinIO with progress tracking
 * 3. Confirm upload to trigger Kafka async indexing
 */
export async function uploadDocument(
  workspaceId: string,
  file: File,
  onProgress?: (percent: number) => void
): Promise<DocumentItem> {
  const contentType = resolveContentType(file);
  const { documentId, uploadUrl } = await requestUploadUrl(workspaceId, {
    fileName: file.name,
    contentType,
    sizeBytes: file.size,
  });

  await uploadToPresignedUrl(uploadUrl, file, onProgress);
  return confirmUpload(workspaceId, documentId);
}
