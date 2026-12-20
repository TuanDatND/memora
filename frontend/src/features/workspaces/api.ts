import { apiRequest } from "@/lib/api-client";
import type { CreateWorkspaceRequest, Workspace } from "@/types/workspace";

export function listWorkspaces(): Promise<Workspace[]> {
  return apiRequest<Workspace[]>({
    method: "GET",
    url: "/api/v1/workspaces",
  });
}

export function createWorkspace(
  payload: CreateWorkspaceRequest
): Promise<Workspace> {
  return apiRequest<Workspace>({
    method: "POST",
    url: "/api/v1/workspaces",
    data: payload,
  });
}
