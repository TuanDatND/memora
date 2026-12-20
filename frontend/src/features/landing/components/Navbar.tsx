import { Link } from "react-router-dom";
import { ArrowUpRight } from "lucide-react";
import { MemoraLogo } from "@/components/brand/MemoraLogo";
import { Button } from "@/components/ui/button";

export function Navbar() {
  return (
    <header className="relative z-10 h-14 px-4 md:px-5 flex items-center gap-4 md:gap-14">
      <Link to="/" aria-label="Memora Home">
        <MemoraLogo />
      </Link>

      <nav className="hidden md:flex items-center gap-9 text-[13px] font-medium text-[#2A2E35]">
        <Link to="/app" className="hover:text-foreground transition-colors">
          Workspaces
        </Link>
        <Link to="/app" className="hover:text-foreground transition-colors">
          Pipeline
        </Link>
        <Link to="/app" className="hover:text-foreground transition-colors">
          Hybrid Search
        </Link>
        <Link to="/app" className="hover:text-foreground transition-colors">
          Citations
        </Link>
      </nav>

      <div className="ml-auto flex items-center gap-2.5 md:gap-4 text-[12.5px] font-medium">
        <Link
          to="/app"
          className="hidden sm:inline-flex text-[#2A2E35] hover:text-foreground transition-colors"
        >
          Sign in
        </Link>
        <Button
          asChild
          variant="outline"
          size="pill"
          className="hidden sm:inline-flex border-[#C4C9CF] bg-white/35 text-foreground hover:bg-white/70"
        >
          <Link to="/app">Try Demo</Link>
        </Button>
        <Button asChild size="pill" className="gap-1">
          <Link to="/app">
            Open Workspace
            <ArrowUpRight className="size-3.5" />
          </Link>
        </Button>
      </div>
    </header>
  );
}
