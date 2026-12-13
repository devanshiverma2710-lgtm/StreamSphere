export type NavItemId =
  | "home"
  | "shorts"
  | "subscriptions"
  | "history"
  | "playlists"
  | "liked"
  | "profile";

export interface NavItemConfig {
  id: NavItemId;
  label: string;
  shortLabel?: string;
  href?: string;
  section: "primary" | "library";
}
