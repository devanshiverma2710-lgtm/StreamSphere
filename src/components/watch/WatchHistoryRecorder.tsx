"use client";

import { useEffect } from "react";
import { useUserLibrary } from "@/components/providers/UserLibraryProvider";

export interface WatchHistoryRecorderProps {
  videoId: string;
}

export function WatchHistoryRecorder({ videoId }: WatchHistoryRecorderProps) {
  const { recordWatch } = useUserLibrary();

  useEffect(() => {
    recordWatch(videoId);
  }, [videoId, recordWatch]);

  return null;
}
