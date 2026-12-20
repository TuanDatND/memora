import { useRef, useState, type DragEvent, type ChangeEvent } from "react";
import { UploadCloud, AlertCircle } from "lucide-react";
import { Progress } from "@/components/ui/progress";
import { cn } from "@/lib/utils";
import { uploadDocument } from "../api";
import type { DocumentItem } from "@/types/document";

interface UploadDropzoneProps {
  workspaceId: string;
  onUploaded: (doc: DocumentItem) => void;
}

const ACCEPTED_EXTENSIONS = [".pdf", ".md", ".markdown", ".txt"];
const MAX_FILE_SIZE_BYTES = 20 * 1024 * 1024; // 20 MB

export function UploadDropzone({
  workspaceId,
  onUploaded,
}: UploadDropzoneProps) {
  const inputRef = useRef<HTMLInputElement | null>(null);
  const [dragging, setDragging] = useState(false);
  const [uploadingFile, setUploadingFile] = useState<string | null>(null);
  const [progress, setProgress] = useState(0);
  const [error, setError] = useState<string | null>(null);

  const validateFile = (file: File): string | null => {
    const lower = file.name.toLowerCase();
    const okExt = ACCEPTED_EXTENSIONS.some((ext) => lower.endsWith(ext));
    if (!okExt) {
      return "Unsupported format. Please upload PDF, Markdown (.md), or TXT.";
    }
    if (file.size > MAX_FILE_SIZE_BYTES) {
      return "File exceeds the 20 MB upload limit.";
    }
    if (file.size === 0) {
      return "File is empty.";
    }
    return null;
  };

  const handleFiles = async (files: FileList | null) => {
    if (!files || files.length === 0) return;
    const file = files[0];
    const validationError = validateFile(file);
    if (validationError) {
      setError(validationError);
      return;
    }

    setError(null);
    setUploadingFile(file.name);
    setProgress(4);

    try {
      const confirmed = await uploadDocument(workspaceId, file, (pct) => {
        setProgress(Math.max(5, pct));
      });
      setProgress(100);
      onUploaded(confirmed);
    } catch (err) {
      setError(
        err instanceof Error
          ? err.message
          : "Upload failed. Check that API Gateway and MinIO are running."
      );
    } finally {
      setTimeout(() => {
        setUploadingFile(null);
        setProgress(0);
      }, 350);
      if (inputRef.current) {
        inputRef.current.value = "";
      }
    }
  };

  const onDrop = (e: DragEvent<HTMLDivElement>) => {
    e.preventDefault();
    setDragging(false);
    if (uploadingFile) return;
    void handleFiles(e.dataTransfer.files);
  };

  const onInputChange = (e: ChangeEvent<HTMLInputElement>) => {
    void handleFiles(e.target.files);
  };

  return (
    <div className="space-y-2">
      <div
        role="button"
        tabIndex={0}
        onClick={() => !uploadingFile && inputRef.current?.click()}
        onKeyDown={(e) => {
          if ((e.key === "Enter" || e.key === " ") && !uploadingFile) {
            e.preventDefault();
            inputRef.current?.click();
          }
        }}
        onDragOver={(e) => {
          e.preventDefault();
          if (!uploadingFile) setDragging(true);
        }}
        onDragLeave={() => setDragging(false)}
        onDrop={onDrop}
        className={cn(
          "group rounded-xl border border-dashed p-3.5 text-center transition-colors cursor-pointer select-none",
          dragging
            ? "border-primary bg-accent/50"
            : "border-input bg-background/60 hover:border-primary/60 hover:bg-white",
          uploadingFile && "pointer-events-none opacity-80"
        )}
      >
        <input
          ref={inputRef}
          type="file"
          accept=".pdf,.md,.markdown,.txt"
          className="hidden"
          onChange={onInputChange}
        />

        <div className="flex flex-col items-center gap-1.5">
          <div className="flex size-8 items-center justify-center rounded-full bg-white border border-border text-muted-foreground group-hover:text-primary transition-colors">
            <UploadCloud className="size-4" />
          </div>
          {uploadingFile ? (
            <div className="w-full space-y-1.5 pt-1">
              <div className="flex items-center justify-between text-[11px] font-mono text-foreground">
                <span className="truncate max-w-[180px]">{uploadingFile}</span>
                <span>{progress}%</span>
              </div>
              <Progress value={progress} />
            </div>
          ) : (
            <>
              <p className="text-xs font-medium text-foreground">
                Add source document
              </p>
              <p className="text-[11px] font-mono text-muted-foreground">
                PDF, MD, TXT · max 20 MB
              </p>
            </>
          )}
        </div>
      </div>

      {error && (
        <div className="flex items-start gap-1.5 rounded-lg border border-destructive/30 bg-destructive/5 px-2.5 py-2 text-[11px] text-destructive">
          <AlertCircle className="size-3.5 shrink-0 mt-0.5" />
          <span>{error}</span>
        </div>
      )}
    </div>
  );
}
