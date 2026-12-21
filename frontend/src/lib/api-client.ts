import axios, { AxiosError, type AxiosRequestConfig } from "axios";

const API_BASE = import.meta.env.VITE_API_BASE_URL ?? "";

export class ApiError extends Error {
  status: number;
  details?: unknown;

  constructor(status: number, message: string, details?: unknown) {
    super(message);
    this.name = "ApiError";
    this.status = status;
    this.details = details;
  }
}

let authTokenProvider: (() => string | null | undefined) | null = null;

export function setAuthTokenProvider(
  provider: (() => string | null | undefined) | null
) {
  authTokenProvider = provider;
}

export function getAuthToken(): string | null | undefined {
  return authTokenProvider?.();
}

export function getApiBaseUrl(): string {
  return API_BASE;
}

export const apiClient = axios.create({
  baseURL: API_BASE,
  timeout: 30_000,
  headers: {
    "Content-Type": "application/json",
  },
});

apiClient.interceptors.request.use((config) => {
  const token = authTokenProvider?.();
  if (token && !config.headers.Authorization) {
    config.headers.Authorization = `Bearer ${token}`;
  }
  return config;
});

apiClient.interceptors.response.use(
  (response) => response,
  (error: AxiosError) => {
    const status = error.response?.status ?? 0;
    const details = error.response?.data;
    const message =
      (typeof details === "object" &&
        details !== null &&
        "message" in details &&
        typeof (details as { message?: unknown }).message === "string" &&
        (details as { message: string }).message) ||
      error.message ||
      `API request failed (${status})`;

    return Promise.reject(new ApiError(status, message, details));
  }
);

export async function apiRequest<T>(config: AxiosRequestConfig): Promise<T> {
  const response = await apiClient.request<T>(config);
  return response.data;
}

/**
 * Direct PUT upload to MinIO Presigned URL (no Gateway Authorization header).
 */
export async function uploadToPresignedUrl(
  uploadUrl: string,
  file: File,
  onProgress?: (percent: number) => void
): Promise<void> {
  await axios.put(uploadUrl, file, {
    headers: {
      "Content-Type": file.type || "application/octet-stream",
    },
    timeout: 5 * 60 * 1000,
    onUploadProgress: (event) => {
      if (!onProgress) return;
      const total = event.total ?? file.size;
      if (total > 0) {
        onProgress(Math.min(100, Math.round((event.loaded * 100) / total)));
      }
    },
  });
}
