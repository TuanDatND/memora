export interface Workspace {
  id: string;
  ownerId: string;
  name: string;
  createdAt: string;
}

export interface CreateWorkspaceRequest {
  name: string;
}
