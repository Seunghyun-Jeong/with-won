import type { Metadata } from "next";
import "./globals.css";

export const metadata: Metadata = { title: "우리은행 직원 시스템" };

export default function RootLayout({ children }: LayoutProps<"/">) {
  return <html lang="ko"><body>{children}</body></html>;
}
