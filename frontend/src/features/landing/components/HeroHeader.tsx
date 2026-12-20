import { Link } from "react-router-dom";
import { ArrowRight } from "lucide-react";
import { Button } from "@/components/ui/button";

export function HeroHeader() {
  return (
    <section className="relative z-10 grid grid-cols-1 md:grid-cols-[minmax(0,1fr)_minmax(0,34vw)] gap-3.5 md:gap-[4vw] px-5 pt-4 md:px-[8.9vw] md:pt-[30px]">
      <div>
        <div className="font-mono text-[11.5px] font-medium tracking-[0.06em] uppercase text-[#2A2E35]">
          Private AI Notebook · Knowledge Base
        </div>
        <h1 className="mt-3.5 font-serif text-[34px] md:text-[clamp(30px,3vw,58px)] leading-[1.05] tracking-[-0.025em] font-normal text-foreground">
          Read your docs.
          <br />
          <em className="italic">Answer with proof.</em>
        </h1>
      </div>

      <div>
        <p className="text-[14px] md:text-[clamp(14px,1.05vw,19px)] leading-[1.55] text-[#2A2E35] md:max-w-[34vw]">
          Drop PDFs, research papers, and Markdown notes into private workspaces.
          Ask questions in plain language and get grounded answers—cited down to
          the exact page.
        </p>
        <div className="mt-3.5 md:mt-5 flex items-center gap-3">
          <Button
            asChild
            size="pill-lg"
            className="transition-transform duration-300 ease-out hover:-translate-y-0.5"
          >
            <Link to="/app">
              Open Workspace
              <ArrowRight className="size-3.5" />
            </Link>
          </Button>
        </div>
      </div>
    </section>
  );
}
