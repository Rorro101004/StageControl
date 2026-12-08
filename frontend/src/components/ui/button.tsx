import * as React from "react";
import { cva, type VariantProps } from "class-variance-authority";
import { cn } from "@/lib/utils";

const buttonVariants = cva(
  "inline-flex items-center justify-center gap-2 whitespace-nowrap font-display text-sm font-bold uppercase tracking-wider border-2 border-[#141413] transition-all focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#D9381E] disabled:pointer-events-none disabled:opacity-50 cursor-pointer",
  {
    variants: {
      variant: {
        primary: "bg-[#D9381E] text-white btn-tactile hover:bg-[#B82D16]",
        secondary: "bg-white text-[#141413] btn-tactile hover:bg-[#EAE7DF]",
        dark: "bg-[#141413] text-white btn-tactile hover:bg-[#2A2A28]",
        ghost: "border-transparent bg-transparent text-[#141413] hover:bg-[#EAE7DF]",
      },
      size: {
        default: "h-9 px-4 py-1.5",
        sm: "h-8 px-3 text-xs",
        lg: "h-11 px-5 text-base",
      },
    },
    defaultVariants: {
      variant: "secondary",
      size: "default",
    },
  }
);

export interface ButtonProps
  extends React.ButtonHTMLAttributes<HTMLButtonElement>,
    VariantProps<typeof buttonVariants> {}

export const Button = React.forwardRef<HTMLButtonElement, ButtonProps>(
  ({ className, variant, size, ...props }, ref) => (
    <button ref={ref} className={cn(buttonVariants({ variant, size }), className)} {...props} />
  )
);
Button.displayName = "Button";
