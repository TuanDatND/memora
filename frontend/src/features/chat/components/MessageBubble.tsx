import {
  Children,
  Fragment,
  cloneElement,
  isValidElement,
  type ReactElement,
  type ReactNode,
} from "react";
import ReactMarkdown from "react-markdown";
import remarkGfm from "remark-gfm";
import { Zap, Clock, Sparkles } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { cn } from "@/lib/utils";
import type { ChatMessage, Citation } from "@/types/chat";

interface MessageBubbleProps {
  message: ChatMessage;
  onSelectCitation: (citations: Citation[], index: number) => void;
}

function injectCitations(
  node: ReactNode,
  citations: Citation[],
  onSelectCitation: (citations: Citation[], index: number) => void
): ReactNode {
  if (!citations || citations.length === 0) return node;

  if (typeof node === "string") {
    const parts = node.split(/(\[\d+\])/g);
    if (parts.length === 1) return node;

    return parts.map((part, idx) => {
      const match = part.match(/^\[(\d+)\]$/);
      if (!match) return <Fragment key={idx}>{part}</Fragment>;

      const citNum = Number(match[1]);
      if (!citations.some((c) => c.index === citNum)) {
        return <Fragment key={idx}>{part}</Fragment>;
      }

      return (
        <button
          key={idx}
          type="button"
          onClick={() => onSelectCitation(citations, citNum)}
          className="mx-0.5 inline-flex items-center justify-center rounded-full bg-accent px-1.5 py-0.5 font-mono text-[10.5px] font-medium text-accent-foreground hover:bg-primary hover:text-white transition-colors align-baseline cursor-pointer leading-none"
          title={`View citation [${citNum}]`}
        >
          {citNum}
        </button>
      );
    });
  }

  if (Array.isArray(node)) {
    return node.map((child, i) => (
      <Fragment key={i}>
        {injectCitations(child, citations, onSelectCitation)}
      </Fragment>
    ));
  }

  if (isValidElement<{ children?: ReactNode }>(node)) {
    // Do not turn [1] inside <code> or <pre> into citation buttons
    if (node.type === "code" || node.type === "pre") {
      return node;
    }
    if (node.props.children === undefined) {
      return node;
    }
    return cloneElement(node as ReactElement<{ children?: ReactNode }>, {
      children: Children.map(node.props.children, (child) =>
        injectCitations(child, citations, onSelectCitation)
      ),
    });
  }

  return node;
}

export function MessageBubble({
  message,
  onSelectCitation,
}: MessageBubbleProps) {
  const isUser = message.role === "USER";

  if (isUser) {
    return (
      <div className="flex justify-end">
        <div className="max-w-[82%] rounded-2xl rounded-br-sm bg-foreground px-4 py-2.5 text-sm leading-relaxed text-white whitespace-pre-wrap">
          {message.content}
        </div>
      </div>
    );
  }

  const citations = message.citations ?? [];

  return (
    <div className="flex flex-col gap-2">
      <div className="rounded-2xl border border-border bg-white px-4 py-3.5 shadow-[0_1px_2px_rgba(15,17,21,0.03)]">
        <div className="mb-2 flex items-center gap-1.5 text-[11px] font-mono uppercase tracking-wider text-muted-foreground">
          <Sparkles className="size-3 text-primary" />
          <span>Memora</span>
          {message.modelUsed && (
            <>
              <span>·</span>
              <span>{message.modelUsed}</span>
            </>
          )}
        </div>

        <div className="text-sm leading-relaxed text-foreground space-y-2.5">
          <ReactMarkdown
            remarkPlugins={[remarkGfm]}
            components={{
              h1: ({ children }) => (
                <h1 className="font-serif text-lg font-medium tracking-tight mt-3 first:mt-0">
                  {injectCitations(children, citations, onSelectCitation)}
                </h1>
              ),
              h2: ({ children }) => (
                <h2 className="font-serif text-base font-medium tracking-tight mt-3 first:mt-0">
                  {injectCitations(children, citations, onSelectCitation)}
                </h2>
              ),
              h3: ({ children }) => (
                <h3 className="text-sm font-semibold mt-2.5 first:mt-0">
                  {injectCitations(children, citations, onSelectCitation)}
                </h3>
              ),
              p: ({ children }) => (
                <p className="leading-relaxed">
                  {injectCitations(children, citations, onSelectCitation)}
                </p>
              ),
              ul: ({ children }) => (
                <ul className="list-disc pl-5 space-y-1.5 marker:text-primary/70">
                  {children}
                </ul>
              ),
              ol: ({ children }) => (
                <ol className="list-decimal pl-5 space-y-1.5 marker:font-mono marker:text-xs marker:text-muted-foreground">
                  {children}
                </ol>
              ),
              li: ({ children }) => (
                <li className="leading-relaxed">
                  {injectCitations(children, citations, onSelectCitation)}
                </li>
              ),
              strong: ({ children }) => (
                <strong className="font-semibold text-foreground">
                  {injectCitations(children, citations, onSelectCitation)}
                </strong>
              ),
              blockquote: ({ children }) => (
                <blockquote className="border-l-2 border-primary/50 pl-3 italic text-foreground/80">
                  {injectCitations(children, citations, onSelectCitation)}
                </blockquote>
              ),
              code: ({ className, children, ...props }) => {
                const isBlock = Boolean(className);
                if (isBlock) {
                  return (
                    <code
                      className={cn("font-mono text-xs", className)}
                      {...props}
                    >
                      {children}
                    </code>
                  );
                }
                return (
                  <code
                    className="rounded-md bg-secondary/90 border border-border/70 px-1.5 py-0.5 font-mono text-[12px] text-foreground"
                    {...props}
                  >
                    {children}
                  </code>
                );
              },
              pre: ({ children }) => (
                <pre className="overflow-x-auto rounded-xl bg-[#14171D] p-3.5 text-xs text-[#E8ECF2] font-mono leading-relaxed">
                  {children}
                </pre>
              ),
              table: ({ children }) => (
                <div className="overflow-x-auto rounded-lg border border-border">
                  <table className="w-full border-collapse text-xs">
                    {children}
                  </table>
                </div>
              ),
              th: ({ children }) => (
                <th className="border-b border-border bg-background/70 px-3 py-1.5 text-left font-mono font-medium">
                  {children}
                </th>
              ),
              td: ({ children }) => (
                <td className="border-b border-border/60 px-3 py-1.5">
                  {injectCitations(children, citations, onSelectCitation)}
                </td>
              ),
            }}
          >
            {message.content}
          </ReactMarkdown>
        </div>

        {/* Inline citation summary pills */}
        {citations.length > 0 && (
          <div className="mt-3 flex flex-wrap items-center gap-1.5 border-t border-border/70 pt-2.5">
            {citations.map((cit) => (
              <button
                key={`${message.id}-${cit.index}`}
                type="button"
                onClick={() => onSelectCitation(citations, cit.index)}
                className={cn(
                  "inline-flex items-center gap-1.5 rounded-full border border-border bg-background/70 px-2.5 py-1 text-[11px] font-mono text-foreground/85 hover:border-primary/60 hover:bg-accent/50 transition-colors cursor-pointer"
                )}
              >
                <span className="font-semibold text-primary">[{cit.index}]</span>
                <span className="max-w-[160px] truncate">{cit.fileName}</span>
                {cit.pageNumber != null && (
                  <span className="text-muted-foreground">p.{cit.pageNumber}</span>
                )}
              </button>
            ))}
          </div>
        )}

        {/* Latency / Cache telemetry */}
        {(message.latencyMs != null || message.cacheHit) && (
          <div className="mt-2 flex items-center gap-2 text-[10.5px] font-mono text-muted-foreground">
            {message.cacheHit && (
              <Badge variant="soft" className="h-4.5 px-1.5 text-[10px] font-mono">
                <Zap className="size-2.5" />
                CACHE HIT
              </Badge>
            )}
            {message.latencyMs != null && (
              <span className="inline-flex items-center gap-1">
                <Clock className="size-2.5" />
                {message.latencyMs} ms
              </span>
            )}
          </div>
        )}
      </div>
    </div>
  );
}
