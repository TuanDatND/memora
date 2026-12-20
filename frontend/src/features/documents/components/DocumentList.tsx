import {
  FileText,
  FileCode2,
  Trash2,
  Loader2,
  CheckCircle2,
  AlertTriangle,
} from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import type { DocumentItem, DocumentStatus } from "@/types/document";

interface DocumentListProps {
  documents: DocumentItem[];
  loading: boolean;
  onDelete: (doc: DocumentItem) => void;
}

function formatBytes(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
}

function StatusPill({ status }: { status: DocumentStatus }) {
  switch (status) {
    case "READY":
      return (
        <Badge
          variant="outline"
          className="h-5 gap-1 border-emerald-200 bg-emerald-50 text-emerald-700 font-mono text-[10px]"
        >
          <CheckCircle2 className="size-2.5" />
          READY
        </Badge>
      );
    case "FAILED":
      return (
        <Badge
          variant="destructive"
          className="h-5 gap-1 font-mono text-[10px]"
        >
          <AlertTriangle className="size-2.5" />
          FAILED
        </Badge>
      );
    case "UPLOADING":
    case "PENDING":
    case "INDEXING":
    case "DELETING":
      return (
        <Badge variant="soft" className="h-5 gap-1 font-mono text-[10px]">
          <Loader2 className="size-2.5 animate-spin" />
          {status}
        </Badge>
      );
    default:
      return (
        <Badge variant="secondary" className="h-5 font-mono text-[10px]">
          {status}
        </Badge>
      );
  }
}

export function DocumentList({
  documents,
  loading,
  onDelete,
}: DocumentListProps) {
  if (loading) {
    return (
      <div className="flex items-center justify-center gap-2 py-8 text-xs text-muted-foreground">
        <Loader2 className="size-3.5 animate-spin" />
        Loading sources...
      </div>
    );
  }

  const visibleDocs = documents.filter((d) => d.status !== "DELETED");

  if (visibleDocs.length === 0) {
    return (
      <div className="rounded-xl border border-dashed border-border/80 px-3 py-6 text-center">
        <p className="text-xs font-medium text-foreground">No sources yet</p>
        <p className="mt-1 text-[11px] text-muted-foreground">
          Upload a PDF or Markdown file above to start asking grounded
          questions.
        </p>
      </div>
    );
  }

  return (
    <ul className="space-y-2">
      {visibleDocs.map((doc) => {
        const isPdf = doc.fileName.toLowerCase().endsWith(".pdf");
        const isDeleting = doc.status === "DELETING";

        return (
          <li
            key={doc.id}
            className="group rounded-xl border border-border bg-white p-2.5 transition-colors hover:border-foreground/20"
          >
            <div className="flex items-start gap-2.5">
              <div className="mt-0.5 flex size-7 shrink-0 items-center justify-center rounded-lg bg-background text-foreground/80">
                {isPdf ? (
                  <FileText className="size-3.5 text-primary" />
                ) : (
                  <FileCode2 className="size-3.5 text-foreground/70" />
                )}
              </div>

              <div className="min-w-0 flex-1">
                <p
                  className="truncate text-xs font-medium text-foreground"
                  title={doc.fileName}
                >
                  {doc.fileName}
                </p>
                <div className="mt-1 flex flex-wrap items-center gap-1.5 text-[10.5px] font-mono text-muted-foreground">
                  <span>{formatBytes(doc.sizeBytes)}</span>
                  {doc.chunkCount > 0 && (
                    <>
                      <span>·</span>
                      <span>{doc.chunkCount} chunks</span>
                    </>
                  )}
                </div>
                <div className="mt-1.5 flex items-center justify-between gap-2">
                  <StatusPill status={doc.status} />
                  <Button
                    type="button"
                    variant="ghost"
                    size="icon"
                    className="size-6 opacity-0 group-hover:opacity-100 text-muted-foreground hover:text-destructive transition-opacity"
                    onClick={() => onDelete(doc)}
                    disabled={isDeleting}
                    title="Delete document"
                  >
                    <Trash2 className="size-3.5" />
                  </Button>
                </div>
                {doc.errorMessage && (
                  <p className="mt-1.5 text-[10.5px] text-destructive line-clamp-2">
                    {doc.errorMessage}
                  </p>
                )}
              </div>
            </div>
          </li>
        );
      })}
    </ul>
  );
}
