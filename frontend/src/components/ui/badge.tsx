import * as React from "react";
import { cva, type VariantProps } from "class-variance-authority";
import { cn } from "@/lib/utils";

const badgeVariants = cva(
  "inline-flex items-center gap-1.5 border border-[#141413] px-2 py-0.5 font-mono-tabular text-[11px] font-bold uppercase tracking-wider",
  {
    variants: {
      variant: {
        default: "bg-white text-[#141413]",
        live: "bg-[#D9381E] text-white",
        hazard: "bg-[#F59E0B] text-[#141413]",
        blue: "bg-[#1D4ED8] text-white",
        emerald: "bg-[#059669] text-white",
        dark: "bg-[#141413] text-white",
        muted: "bg-[#EAE7DF] text-[#5C5A52] border-[#DCD9D0]",
      },
    },
    defaultVariants: {
      variant: "default",
    },
  }
);

export interface BadgeProps
  extends React.HTMLAttributes<HTMLSpanElement>,
    VariantProps<typeof badgeVariants> {}

export function Badge({ className, variant, ...props }: BadgeProps) {
  return <span className={cn(badgeVariants({ variant }), className)} {...props} />;
}
