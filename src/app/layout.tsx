import type { Metadata, Viewport } from "next";
import { JetBrains_Mono, Plus_Jakarta_Sans } from "next/font/google";
import { StreamSphereShell } from "@/components/layout/StreamSphereShell";
import { UserLibraryProvider } from "@/components/providers/UserLibraryProvider";
import { MOCK_VIDEOS } from "@/data/mockVideos";
import "./globals.css";

const plusJakartaSans = Plus_Jakarta_Sans({
  variable: "--font-plus-jakarta-sans",
  subsets: ["latin"],
  display: "swap",
});

const jetbrainsMono = JetBrains_Mono({
  variable: "--font-jetbrains-mono",
  subsets: ["latin"],
  display: "swap",
});

export const metadata: Metadata = {
  title: {
    default: "StreamSphere — Modern Video Streaming",
    template: "%s | StreamSphere",
  },
  description:
    "Discover, watch, and organize high-craft videos across technology, design, science, music, and gaming on StreamSphere.",
};

export const viewport: Viewport = {
  themeColor: "#090b10",
  colorScheme: "dark",
  width: "device-width",
  initialScale: 1,
};

export default function RootLayout({ children }: LayoutProps<"/">) {
  return (
    <html
      lang="en"
      className={`${plusJakartaSans.variable} ${jetbrainsMono.variable} h-full dark`}
    >
      <body className="min-h-dvh flex flex-col bg-surface-base text-text-primary font-sans antialiased">
        <UserLibraryProvider>
          <StreamSphereShell searchableVideos={MOCK_VIDEOS}>
            {children}
          </StreamSphereShell>
        </UserLibraryProvider>
      </body>
    </html>
  );
}
