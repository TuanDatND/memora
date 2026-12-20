import { cn } from "@/lib/utils";

interface MemoraLogoProps {
  className?: string;
  showWordmark?: boolean;
}

export function MemoraLogo({ className, showWordmark = true }: MemoraLogoProps) {
  return (
    <span
      className={cn(
        "inline-flex items-center gap-2 font-semibold text-[22px] leading-none tracking-[-0.035em] text-foreground select-none",
        className
      )}
    >
      <svg
        viewBox="0 0 24 24"
        className="w-[21px] h-[21px] shrink-0"
        fill="none"
        aria-hidden="true"
      >
        <rect
          x="2"
          y="3"
          width="14"
          height="18"
          rx="3"
          fill="currentColor"
        />
        <path
          d="M6 8.5h6M6 12h4.5M6 15.5h3"
          stroke="var(--background)"
          strokeWidth="1.7"
          strokeLinecap="round"
        />
        <circle cx="18.5" cy="12" r="3.5" fill="var(--primary)" />
      </svg>
      {showWordmark && <span>Memora</span>}
    </span>
  );
}
