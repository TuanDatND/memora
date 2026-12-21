import { useState } from "react";
import {
  BookOpenCheck,
  Check,
  ChevronLeft,
  ChevronRight,
  Copy,
  ExternalLink,
  FileText,
  Loader2,
  Maximize2,
} from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { getDocumentViewUrl } from "@/features/documents/api";
import { cn } from "@/lib/utils";
import type { Citation } from "@/types/chat";

interface CitationDrawerProps {
  workspaceId: string | null;
  citations: Citation[];
  activeIndex: number | null;
  onSelectIndex: (index: number) => void;
}

export function CitationDrawer({
  workspaceId,
  citations,
  activeIndex,
  onSelectIndex,
}: CitationDrawerProps) {
  const [viewerOpen, setViewerOpen] = useState(false);
  const [openingFile, setOpeningFile] = useState(false);
  const [openFileError, setOpenFileError] = useState<string | null>(null);
  const [copied, setCopied] = useState(false);

  const selectedPos = citations.findIndex((c) => c.index === activeIndex);
  const activeCitation =
    selectedPos >= 0 ? citations[selectedPos] : citations[0] ?? null;

  const handleOpenCitation = (cit: Citation) => {
    onSelectIndex(cit.index);
    setOpenFileError(null);
    setCopied(false);
    setViewerOpen(true);
  };

  const handleNavigate = (delta: number) => {
    if (citations.length === 0) return;
    const currentPos = selectedPos >= 0 ? selectedPos : 0;
    const nextPos = currentPos + delta;
    if (nextPos < 0 || nextPos >= citations.length) return;
    onSelectIndex(citations[nextPos].index);
    setOpenFileError(null);
    setCopied(false);
  };

  const handleCopyPassage = async () => {
    if (!activeCitation) return;
    const text = activeCitation.content?.trim() || activeCitation.snippet;
    try {
      await navigator.clipboard.writeText(text);
      setCopied(true);
      window.setTimeout(() => setCopied(false), 1800);
    } catch {
      // Ignore clipboard failures in restricted contexts
    }
  };

  const handleOpenOriginalFile = async () => {
    if (!workspaceId || !activeCitation) return;
    setOpeningFile(true);
    setOpenFileError(null);
    try {
      const res = await getDocumentViewUrl(
        workspaceId,
        activeCitation.documentId
      );
      const isPdf =
        res.contentType.toLowerCase().includes("pdf") ||
        res.fileName.toLowerCase().endsWith(".pdf");
      const targetUrl =
        isPdf && activeCitation.pageNumber != null
          ? `${res.viewUrl}#page=${activeCitation.pageNumber}`
          : res.viewUrl;
      window.open(targetUrl, "_blank", "noopener,noreferrer");
    } catch (err) {
      setOpenFileError(
        err instanceof Error
          ? err.message
          : "Không thể mở tài liệu gốc. File có thể đã bị xóa."
      );
    } finally {
      setOpeningFile(false);
    }
  };

  const fullText =
    activeCitation?.content?.trim() || activeCitation?.snippet || "";
  const isLegacySnippetOnly =
    activeCitation != null && !activeCitation.content?.trim();

  return (
    <>
      <aside className="flex h-full flex-col rounded-2xl border border-border bg-card overflow-hidden">
        <div className="flex items-center justify-between border-b border-border px-4 py-3">
          <div className="flex items-center gap-2">
            <BookOpenCheck className="size-4 text-primary" />
            <span className="font-mono text-[11px] font-medium uppercase tracking-wider text-muted-foreground">
              Grounded Citations
            </span>
          </div>
          {citations.length > 0 && (
            <Badge variant="soft" className="font-mono text-[10.5px]">
              {citations.length} {citations.length === 1 ? "source" : "sources"}
            </Badge>
          )}
        </div>

        <div className="flex-1 overflow-y-auto p-3.5 space-y-2.5">
          {citations.length === 0 ? (
            <div className="flex h-full flex-col items-center justify-center px-4 text-center">
              <div className="flex size-10 items-center justify-center rounded-full bg-background border border-border text-muted-foreground mb-3">
                <FileText className="size-4" />
              </div>
              <p className="font-serif text-base text-foreground">
                Citations appear here
              </p>
              <p className="mt-1 text-xs text-muted-foreground leading-relaxed">
                Ask a question in the notebook to inspect the exact passages and
                page numbers backing each answer.
              </p>
            </div>
          ) : (
            citations.map((cit) => {
              const isSelected = activeIndex === cit.index;
              return (
                <button
                  key={`${cit.documentId}-${cit.index}`}
                  type="button"
                  onClick={() => handleOpenCitation(cit)}
                  className={cn(
                    "group w-full text-left rounded-xl border p-3 transition-all cursor-pointer",
                    isSelected
                      ? "border-primary bg-accent/35 shadow-xs"
                      : "border-border bg-background/40 hover:bg-white"
                  )}
                >
                  <div className="flex items-center justify-between gap-2">
                    <div className="flex items-center gap-2 min-w-0">
                      <span className="inline-flex size-5 shrink-0 items-center justify-center rounded-full bg-primary text-[11px] font-mono font-semibold text-white">
                        {cit.index}
                      </span>
                      <span
                        className="truncate text-xs font-medium text-foreground"
                        title={cit.fileName}
                      >
                        {cit.fileName}
                      </span>
                    </div>
                    {cit.pageNumber != null && (
                      <Badge
                        variant="outline"
                        className="shrink-0 font-mono text-[10px]"
                      >
                        p. {cit.pageNumber}
                      </Badge>
                    )}
                  </div>

                  <blockquote className="mt-2.5 border-l-2 border-primary/50 pl-2.5 text-xs leading-relaxed text-foreground/85 whitespace-pre-wrap line-clamp-4">
                    {cit.snippet}
                  </blockquote>

                  <div className="mt-2 flex items-center justify-end gap-1 text-[11px] text-muted-foreground group-hover:text-primary transition-colors">
                    <Maximize2 className="size-3" />
                    <span>View full source</span>
                  </div>
                </button>
              );
            })
          )}
        </div>
      </aside>

      <Dialog open={viewerOpen && activeCitation != null} onOpenChange={setViewerOpen}>
        <DialogContent className="sm:max-w-2xl max-h-[85vh] flex flex-col">
          {activeCitation && (
            <>
              <DialogHeader className="pr-6">
                <div className="flex items-center gap-2 flex-wrap">
                  <span className="inline-flex size-6 shrink-0 items-center justify-center rounded-full bg-primary text-xs font-mono font-semibold text-white">
                    {activeCitation.index}
                  </span>
                  <DialogTitle className="text-base truncate max-w-[440px]">
                    {activeCitation.fileName}
                  </DialogTitle>
                  {activeCitation.pageNumber != null && (
                    <Badge variant="outline" className="font-mono text-[11px]">
                      Page {activeCitation.pageNumber}
                    </Badge>
                  )}
                </div>
                <DialogDescription>
                  Retrieved passage backing citation [{activeCitation.index}]
                </DialogDescription>
              </DialogHeader>

              <div className="flex-1 min-h-0 overflow-y-auto rounded-xl border border-border bg-background/60 p-4">
                <p className="text-sm leading-relaxed text-foreground whitespace-pre-wrap break-words">
                  {fullText}
                </p>
                {isLegacySnippetOnly && (
                  <p className="mt-3 border-t border-border pt-2.5 text-xs text-muted-foreground">
                    This older message only saved a short snippet. Open the
                    original file below to read the full page.
                  </p>
                )}
              </div>

              {openFileError && (
                <p className="text-xs text-destructive">{openFileError}</p>
              )}

              <DialogFooter className="sm:justify-between items-center gap-2">
                <div className="flex items-center gap-1.5">
                  {citations.length > 1 && (
                    <>
                      <Button
                        type="button"
                        variant="outline"
                        size="sm"
                        disabled={selectedPos <= 0}
                        onClick={() => handleNavigate(-1)}
                        className="h-8 px-2"
                        aria-label="Previous source"
                      >
                        <ChevronLeft className="size-4" />
                      </Button>
                      <span className="font-mono text-xs text-muted-foreground px-1">
                        {Math.max(selectedPos, 0) + 1} / {citations.length}
                      </span>
                      <Button
                        type="button"
                        variant="outline"
                        size="sm"
                        disabled={
                          selectedPos < 0 || selectedPos >= citations.length - 1
                        }
                        onClick={() => handleNavigate(1)}
                        className="h-8 px-2"
                        aria-label="Next source"
                      >
                        <ChevronRight className="size-4" />
                      </Button>
                    </>
                  )}
                </div>

                <div className="flex items-center gap-2">
                  <Button
                    type="button"
                    variant="outline"
                    size="sm"
                    onClick={() => void handleCopyPassage()}
                    className="gap-1.5"
                  >
                    {copied ? (
                      <>
                        <Check className="size-3.5 text-primary" />
                        Copied
                      </>
                    ) : (
                      <>
                        <Copy className="size-3.5" />
                        Copy text
                      </>
                    )}
                  </Button>

                  <Button
                    type="button"
                    size="sm"
                    disabled={!workspaceId || openingFile}
                    onClick={() => void handleOpenOriginalFile()}
                    className="gap-1.5"
                  >
                    {openingFile ? (
                      <Loader2 className="size-3.5 animate-spin" />
                    ) : (
                      <ExternalLink className="size-3.5" />
                    )}
                    {activeCitation.pageNumber != null
                      ? `Open file (p. ${activeCitation.pageNumber})`
                      : "Open original file"}
                  </Button>
                </div>
              </DialogFooter>
            </>
          )}
        </DialogContent>
      </Dialog>
    </>
  );
}
