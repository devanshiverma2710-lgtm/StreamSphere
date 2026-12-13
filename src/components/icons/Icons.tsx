import { useId, type ReactNode } from "react";

export interface IconProps {
  className?: string;
  size?: number;
  title?: string;
}

interface SvgFrameProps extends IconProps {
  children: ReactNode;
  viewBox?: string;
  filled?: boolean;
}

function SvgFrame({
  children,
  className = "",
  size = 20,
  title,
  viewBox = "0 0 24 24",
  filled = false,
}: SvgFrameProps) {
  return (
    <svg
      width={size}
      height={size}
      viewBox={viewBox}
      fill={filled ? "currentColor" : "none"}
      stroke={filled ? "none" : "currentColor"}
      strokeWidth={1.75}
      strokeLinecap="round"
      strokeLinejoin="round"
      className={`shrink-0 ${className}`.trim()}
      role={title ? "img" : undefined}
      aria-hidden={title ? undefined : true}
    >
      {title ? <title>{title}</title> : null}
      {children}
    </svg>
  );
}

export function StreamSphereLogoMark({
  className = "",
  size = 30,
  title,
}: IconProps) {
  const gradientId = useId();

  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 32 32"
      fill="none"
      className={`shrink-0 ${className}`.trim()}
      role={title ? "img" : undefined}
      aria-hidden={title ? undefined : true}
    >
      {title ? <title>{title}</title> : null}
      <defs>
        <linearGradient
          id={gradientId}
          x1="2"
          y1="2"
          x2="30"
          y2="30"
          gradientUnits="userSpaceOnUse"
        >
          <stop offset="0%" stopColor="#6366f1" />
          <stop offset="100%" stopColor="#22d3ee" />
        </linearGradient>
      </defs>
      <rect
        x="2"
        y="2"
        width="28"
        height="28"
        rx="9"
        fill={`url(#${gradientId})`}
      />
      <path
        d="M13.2 11.15a.85.85 0 0 1 1.28-.73l7.35 4.45a.85.85 0 0 1 0 1.46l-7.35 4.45a.85.85 0 0 1-1.28-.73v-8.9Z"
        fill="#ffffff"
      />
    </svg>
  );
}

export function MenuIcon(props: IconProps) {
  return (
    <SvgFrame {...props}>
      <path d="M4 6.5h16" />
      <path d="M4 12h16" />
      <path d="M4 17.5h16" />
    </SvgFrame>
  );
}

export function SearchIcon(props: IconProps) {
  return (
    <SvgFrame {...props}>
      <circle cx="11" cy="11" r="7" />
      <path d="m20 20-3.8-3.8" />
    </SvgFrame>
  );
}

export function CloseIcon(props: IconProps) {
  return (
    <SvgFrame {...props}>
      <path d="M18 6 6 18" />
      <path d="m6 6 12 12" />
    </SvgFrame>
  );
}

export function CreateVideoIcon(props: IconProps) {
  return (
    <SvgFrame {...props}>
      <rect x="3" y="5.5" width="13.5" height="13" rx="3" />
      <path d="m16.5 10.5 4.5-2.7v8.4l-4.5-2.7" />
      <path d="M9.75 9.25v5.5" />
      <path d="M7 12h5.5" />
    </SvgFrame>
  );
}

export function BellIcon(props: IconProps) {
  return (
    <SvgFrame {...props}>
      <path d="M18 8.5a6 6 0 1 0-12 0c0 6.5-2.5 8-2.5 8h17s-2.5-1.5-2.5-8Z" />
      <path d="M10.3 20a2 2 0 0 0 3.4 0" />
    </SvgFrame>
  );
}

export function HomeIcon({
  filled = false,
  ...props
}: IconProps & { filled?: boolean }) {
  return (
    <SvgFrame {...props} filled={filled}>
      <path d="M3.5 10.5 12 3.5l8.5 7v9.5a1 1 0 0 1-1 1h-5v-6h-5v6h-5a1 1 0 0 1-1-1v-9.5Z" />
    </SvgFrame>
  );
}

export function ShortsIcon(props: IconProps) {
  return (
    <SvgFrame {...props}>
      <path d="M14.5 3.2 7.2 7.5a2.6 2.6 0 0 0-1.2 2.2c0 1 .5 1.9 1.4 2.4l1.3.7-1.5.9A2.6 2.6 0 0 0 6 15.9a2.6 2.6 0 0 0 3.9 2.2l7.3-4.3a2.6 2.6 0 0 0 1.2-2.2c0-1-.5-1.9-1.4-2.4l-1.3-.7 1.5-.9A2.6 2.6 0 0 0 18.4 5.4a2.6 2.6 0 0 0-3.9-2.2Z" />
      <path d="m10.8 9.6 3.7 2.2-3.7 2.2V9.6Z" fill="currentColor" stroke="none" />
    </SvgFrame>
  );
}

export function SubscriptionsIcon(props: IconProps) {
  return (
    <SvgFrame {...props}>
      <rect x="4" y="8" width="16" height="12" rx="2.5" />
      <path d="M7 5h10" />
      <path d="M9.5 2.5h5" />
      <path d="m10.5 11.75 4 2.25-4 2.25v-4.5Z" fill="currentColor" stroke="none" />
    </SvgFrame>
  );
}

export function HistoryIcon(props: IconProps) {
  return (
    <SvgFrame {...props}>
      <path d="M3.5 12a8.5 8.5 0 1 0 2.5-6" />
      <path d="M3.5 4.5v3.8h3.8" />
      <path d="M12 7.5v4.8l3.2 1.9" />
    </SvgFrame>
  );
}

export function PlaylistsIcon(props: IconProps) {
  return (
    <SvgFrame {...props}>
      <path d="M4 6.5h12" />
      <path d="M4 11.5h12" />
      <path d="M4 16.5h7" />
      <path d="m14.5 14.5 5 2.75-5 2.75v-5.5Z" fill="currentColor" stroke="none" />
    </SvgFrame>
  );
}

export function LikedVideosIcon({
  filled = false,
  ...props
}: IconProps & { filled?: boolean }) {
  return (
    <SvgFrame {...props} filled={filled}>
      <path d="M7.5 10.5V20H4.5A1.5 1.5 0 0 1 3 18.5v-6.5A1.5 1.5 0 0 1 4.5 10.5h3Zm0 0 3.3-6.6a1.4 1.4 0 0 1 2.6.6v3.5h5.2a1.9 1.9 0 0 1 1.85 2.3l-1.35 6.8a2.2 2.2 0 0 1-2.15 1.75H7.5" />
    </SvgFrame>
  );
}

export function VerifiedIcon(props: IconProps) {
  return (
    <SvgFrame {...props} size={props.size ?? 14}>
      <circle cx="12" cy="12" r="9.5" fill="currentColor" stroke="none" />
      <path
        d="m8.6 12.2 2.2 2.2 4.6-4.7"
        stroke="#090b10"
        strokeWidth="2.1"
      />
    </SvgFrame>
  );
}

export function ArrowLeftIcon(props: IconProps) {
  return (
    <SvgFrame {...props}>
      <path d="M19 12H5" />
      <path d="m11 6-6 6 6 6" />
    </SvgFrame>
  );
}

export function ChevronIcon({
  direction = "right",
  ...props
}: IconProps & { direction?: "left" | "right" }) {
  return (
    <SvgFrame {...props}>
      {direction === "left" ? (
        <path d="m14.5 6-6 6 6 6" />
      ) : (
        <path d="m9.5 6 6 6-6 6" />
      )}
    </SvgFrame>
  );
}

export function PlayIcon({
  filled = true,
  ...props
}: IconProps & { filled?: boolean }) {
  return (
    <SvgFrame {...props} filled={filled}>
      <path d="M7.5 5.6a.9.9 0 0 1 1.36-.77l10.6 6.4a.9.9 0 0 1 0 1.54l-10.6 6.4a.9.9 0 0 1-1.36-.77V5.6Z" />
    </SvgFrame>
  );
}

export function PauseIcon(props: IconProps) {
  return (
    <SvgFrame {...props} filled>
      <rect x="6.5" y="5" width="4" height="14" rx="1.2" />
      <rect x="13.5" y="5" width="4" height="14" rx="1.2" />
    </SvgFrame>
  );
}

export function VolumeIcon(props: IconProps) {
  return (
    <SvgFrame {...props}>
      <path d="M11 5.5 6.5 9H3.5v6h3l4.5 3.5V5.5Z" />
      <path d="M15.5 8.5a5 5 0 0 1 0 7" />
      <path d="M18.3 6a8.5 8.5 0 0 1 0 12" />
    </SvgFrame>
  );
}

export function VolumeMuteIcon(props: IconProps) {
  return (
    <SvgFrame {...props}>
      <path d="M11 5.5 6.5 9H3.5v6h3l4.5 3.5V5.5Z" />
      <path d="m16 9.5 5 5" />
      <path d="m21 9.5-5 5" />
    </SvgFrame>
  );
}

export function FullscreenIcon(props: IconProps) {
  return (
    <SvgFrame {...props}>
      <path d="M8 3.5H4.5a1 1 0 0 0-1 1V8" />
      <path d="M16 3.5h3.5a1 1 0 0 1 1 1V8" />
      <path d="M8 20.5H4.5a1 1 0 0 1-1-1V16" />
      <path d="M16 20.5h3.5a1 1 0 0 0 1-1V16" />
    </SvgFrame>
  );
}

export function ShareIcon(props: IconProps) {
  return (
    <SvgFrame {...props}>
      <path d="M15 5.5 20.5 11 15 16.5" />
      <path d="M20 11H10.5a6.5 6.5 0 0 0-6.5 6.5v1" />
    </SvgFrame>
  );
}

export function ThumbsDownIcon({
  filled = false,
  ...props
}: IconProps & { filled?: boolean }) {
  return (
    <SvgFrame {...props} filled={filled}>
      <path d="M7.5 13.5V4H4.5A1.5 1.5 0 0 0 3 5.5V12a1.5 1.5 0 0 0 1.5 1.5h3Zm0 0 3.3 6.6a1.4 1.4 0 0 0 2.6-.6V16h5.2a1.9 1.9 0 0 0 1.85-2.3l-1.35-6.8A2.2 2.2 0 0 0 16.95 5.15H7.5" />
    </SvgFrame>
  );
}

export function CheckIcon(props: IconProps) {
  return (
    <SvgFrame {...props}>
      <path d="m5 12.5 4.5 4.5L19 7.5" />
    </SvgFrame>
  );
}

export function UserIcon({
  filled = false,
  ...props
}: IconProps & { filled?: boolean }) {
  return (
    <SvgFrame {...props} filled={filled}>
      <circle cx="12" cy="8" r="4" />
      <path d="M4.5 20a7.5 7.5 0 0 1 15 0" />
    </SvgFrame>
  );
}

export function PlusIcon(props: IconProps) {
  return (
    <SvgFrame {...props}>
      <path d="M12 5v14" />
      <path d="M5 12h14" />
    </SvgFrame>
  );
}

export function TrashIcon(props: IconProps) {
  return (
    <SvgFrame {...props}>
      <path d="M4 7h16" />
      <path d="M9.5 4h5" />
      <path d="M6.5 7v12a2 2 0 0 0 2 2h7a2 2 0 0 0 2-2V7" />
      <path d="M10 11v6" />
      <path d="M14 11v6" />
    </SvgFrame>
  );
}

export function LockIcon(props: IconProps) {
  return (
    <SvgFrame {...props}>
      <rect x="5" y="11" width="14" height="9.5" rx="2.5" />
      <path d="M8 11V7.5a4 4 0 0 1 8 0V11" />
    </SvgFrame>
  );
}

export function GlobeIcon(props: IconProps) {
  return (
    <SvgFrame {...props}>
      <circle cx="12" cy="12" r="9" />
      <path d="M3.6 9h16.8" />
      <path d="M3.6 15h16.8" />
      <path d="M12 3a13.5 13.5 0 0 1 0 18" />
      <path d="M12 3a13.5 13.5 0 0 0 0 18" />
    </SvgFrame>
  );
}

export function EditIcon(props: IconProps) {
  return (
    <SvgFrame {...props}>
      <path d="M12 20h9" />
      <path d="M16.5 3.5a2.12 2.12 0 0 1 3 3L7 19l-4 1 1-4Z" />
    </SvgFrame>
  );
}

export function BookmarkPlusIcon(props: IconProps) {
  return (
    <SvgFrame {...props}>
      <path d="M19 21 12 16l-7 5V5a2 2 0 0 1 2-2h6" />
      <path d="M16 5h6" />
      <path d="M19 2v6" />
    </SvgFrame>
  );
}
