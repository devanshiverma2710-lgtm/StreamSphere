import { HomeFeed } from "@/components/feed/HomeFeed";
import { MOCK_VIDEOS } from "@/data/mockVideos";
import { VIDEO_CATEGORIES } from "@/types/video";

export default function HomePage() {
  return <HomeFeed videos={MOCK_VIDEOS} categories={VIDEO_CATEGORIES} />;
}
