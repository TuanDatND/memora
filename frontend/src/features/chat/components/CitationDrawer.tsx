import { BookOpenCheck, FileText } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { cn } from "@/lib/utils";
import type { Citation } from "@/types/chat";

interface CitationDrawerProps {
  citations: Citation[];
  activeIndex: number | null;
  onSelectIndex: (index: number) => void;
}

export function CitationDrawer({
  citations,
  activeIndex,
  onSelectIndex,
}: CitationDrawerProps) {
  return (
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
              <div
                key={`${cit.documentId}-${cit.index}`}
                onClick={() => onSelectIndex(cit.index)}
                className={cn(
                  "rounded-xl border p-3 transition-all cursor-pointer",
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

                <blockquote className="mt-2.5 border-l-2 border-primary/50 pl-2.5 text-xs leading-relaxed text-foreground/85 whitespace-pre-wrap">
                  {cit.snippet}
                </blockquote>
              </div>
            );
          })
        )}
      </div>
    </aside>
  );
}
