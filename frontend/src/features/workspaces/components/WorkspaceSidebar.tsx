import { FolderOpen, Plus, RefreshCw } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Separator } from "@/components/ui/separator";
import { cn } from "@/lib/utils";
import type { Workspace } from "@/types/workspace";
import type { DocumentItem } from "@/types/document";
import { UploadDropzone } from "@/features/documents/components/UploadDropzone";
import { DocumentList } from "@/features/documents/components/DocumentList";

interface WorkspaceSidebarProps {
  workspaces: Workspace[];
  activeWorkspaceId: string | null;
  onSelectWorkspace: (id: string) => void;
  onOpenCreateWorkspace: () => void;
  documents: DocumentItem[];
  loadingDocs: boolean;
  onDocumentUploaded: (doc: DocumentItem) => void;
  onDeleteDocument: (doc: DocumentItem) => void;
  onRefreshDocuments: () => void;
}

export function WorkspaceSidebar({
  workspaces,
  activeWorkspaceId,
  onSelectWorkspace,
  onOpenCreateWorkspace,
  documents,
  loadingDocs,
  onDocumentUploaded,
  onDeleteDocument,
  onRefreshDocuments,
}: WorkspaceSidebarProps) {
  return (
    <aside className="flex h-full flex-col rounded-2xl border border-border bg-card overflow-hidden">
      {/* Workspaces section */}
      <div className="p-3.5">
        <div className="flex items-center justify-between mb-2.5">
          <span className="font-mono text-[11px] font-medium uppercase tracking-wider text-muted-foreground">
            Workspaces
          </span>
          <Button
            type="button"
            variant="ghost"
            size="sm"
            className="h-7 px-2 text-xs gap-1"
            onClick={onOpenCreateWorkspace}
          >
            <Plus className="size-3.5" />
            New
          </Button>
        </div>

        {workspaces.length === 0 ? (
          <Button
            type="button"
            variant="outline"
            size="sm"
            className="w-full justify-start gap-2 text-xs"
            onClick={onOpenCreateWorkspace}
          >
            <Plus className="size-3.5" />
            Create your first workspace
          </Button>
        ) : (
          <div className="space-y-1 max-h-40 overflow-y-auto pr-0.5">
            {workspaces.map((ws) => {
              const active = ws.id === activeWorkspaceId;
              return (
                <button
                  key={ws.id}
                  type="button"
                  onClick={() => onSelectWorkspace(ws.id)}
                  className={cn(
                    "w-full flex items-center gap-2 rounded-lg px-2.5 py-2 text-left text-xs font-medium transition-colors cursor-pointer",
                    active
                      ? "bg-foreground text-white"
                      : "text-foreground/80 hover:bg-secondary"
                  )}
                >
                  <FolderOpen
                    className={cn(
                      "size-3.5 shrink-0",
                      active ? "text-primary" : "text-muted-foreground"
                    )}
                  />
                  <span className="truncate">{ws.name}</span>
                </button>
              );
            })}
          </div>
        )}
      </div>

      <Separator />

      {/* Sources / Documents section */}
      <div className="flex-1 flex flex-col min-h-0 p-3.5">
        <div className="flex items-center justify-between mb-2.5">
          <span className="font-mono text-[11px] font-medium uppercase tracking-wider text-muted-foreground">
            Sources ({documents.filter((d) => d.status !== "DELETED").length})
          </span>
          {activeWorkspaceId && (
            <Button
              type="button"
              variant="ghost"
              size="icon"
              className="size-6 text-muted-foreground"
              onClick={onRefreshDocuments}
              title="Refresh sources"
            >
              <RefreshCw className="size-3" />
            </Button>
          )}
        </div>

        {activeWorkspaceId ? (
          <div className="flex-1 flex flex-col gap-3 min-h-0">
            <UploadDropzone
              workspaceId={activeWorkspaceId}
              onUploaded={onDocumentUploaded}
            />
            <div className="flex-1 overflow-y-auto pr-0.5">
              <DocumentList
                documents={documents}
                loading={loadingDocs}
                onDelete={onDeleteDocument}
              />
            </div>
          </div>
        ) : (
          <p className="text-xs text-muted-foreground">
            Select or create a workspace to manage documents.
          </p>
        )}
      </div>
    </aside>
  );
}
