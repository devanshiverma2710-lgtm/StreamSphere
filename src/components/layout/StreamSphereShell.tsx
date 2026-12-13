"use client";

import { usePathname, useRouter, useSearchParams } from "next/navigation";
import {
  createContext,
  Suspense,
  useCallback,
  useContext,
  useEffect,
  useId,
  useMemo,
  useState,
  useSyncExternalStore,
  type ReactNode,
} from "react";
import { Sidebar, type SidebarProps } from "@/components/layout/Sidebar";
import { TopNavbar } from "@/components/layout/TopNavbar";
import { useUserLibrary } from "@/components/providers/UserLibraryProvider";
import { getRankedSuggestions } from "@/lib/search";
import type { NavItemId } from "@/types/navigation";
import type { UserProfile } from "@/types/user";
import type { Video } from "@/types/video";

export interface StreamSphereLayoutContextValue {
  searchQuery: string;
  setSearchQuery: (query: string) => void;
  activeNav: NavItemId;
  setActiveNav: (item: NavItemId) => void;
  resetFeedFilters: () => void;
}

const StreamSphereLayoutContext =
  createContext<StreamSphereLayoutContextValue | null>(null);

export function useStreamSphereLayout(): StreamSphereLayoutContextValue {
  const context = useContext(StreamSphereLayoutContext);
  if (!context) {
    throw new Error(
      "useStreamSphereLayout must be used within a StreamSphereShell.",
    );
  }
  return context;
}

export interface StreamSphereShellProps {
  children: ReactNode;
  searchableVideos?: readonly Video[];
}

const DESKTOP_MEDIA_QUERY = "(min-width: 1024px)";

function subscribeToDesktopViewport(onStoreChange: () => void): () => void {
  const mediaQuery = window.matchMedia(DESKTOP_MEDIA_QUERY);
  mediaQuery.addEventListener("change", onStoreChange);
  return () => mediaQuery.removeEventListener("change", onStoreChange);
}

function getDesktopViewportSnapshot(): boolean {
  return window.matchMedia(DESKTOP_MEDIA_QUERY).matches;
}

function getDesktopViewportServerSnapshot(): boolean {
  return true;
}

interface SearchAwareNavbarProps {
  searchDraft: string | null;
  searchableVideos: readonly Video[];
  onSearchChange: (value: string) => void;
  onSearchSubmit: (value: string) => void;
  onClearSearch: () => void;
  onSelectSuggestion: (video: Video) => void;
  onToggleSidebar: () => void;
  isSidebarExpanded: boolean;
  sidebarId: string;
  onLogoClick: () => void;
  userProfile: UserProfile;
}

function SearchAwareNavbar({
  searchDraft,
  searchableVideos,
  onSearchChange,
  onSearchSubmit,
  onClearSearch,
  onSelectSuggestion,
  onToggleSidebar,
  isSidebarExpanded,
  sidebarId,
  onLogoClick,
  userProfile,
}: SearchAwareNavbarProps) {
  const pathname = usePathname();
  const searchParams = useSearchParams();
  const urlQuery = pathname === "/search" ? (searchParams.get("q") ?? "") : "";
  const effectiveQuery = searchDraft ?? urlQuery;

  const suggestions = useMemo(
    () => getRankedSuggestions(effectiveQuery, searchableVideos),
    [effectiveQuery, searchableVideos],
  );

  return (
    <TopNavbar
      searchQuery={effectiveQuery}
      suggestions={suggestions}
      onSearchChange={onSearchChange}
      onSearchSubmit={onSearchSubmit}
      onClearSearch={onClearSearch}
      onSelectSuggestion={onSelectSuggestion}
      onToggleSidebar={onToggleSidebar}
      isSidebarExpanded={isSidebarExpanded}
      sidebarId={sidebarId}
      onLogoClick={onLogoClick}
      userProfile={userProfile}
    />
  );
}

function resolveNavFromPathname(
  pathname: string,
  homeSelection: NavItemId,
): NavItemId {
  if (pathname === "/subscriptions") {
    return "subscriptions";
  }
  if (pathname === "/history") {
    return "history";
  }
  if (pathname === "/playlists" || pathname.startsWith("/playlists/")) {
    return "playlists";
  }
  if (pathname === "/liked") {
    return "liked";
  }
  if (pathname === "/profile") {
    return "profile";
  }
  if (pathname === "/") {
    return homeSelection === "shorts" ? "shorts" : "home";
  }
  return homeSelection;
}

function RouteAwareSidebar({
  homeSelection,
  ...sidebarProps
}: Omit<SidebarProps, "activeItem"> & { homeSelection: NavItemId }) {
  const pathname = usePathname();
  const activeItem = resolveNavFromPathname(pathname, homeSelection);
  return <Sidebar {...sidebarProps} activeItem={activeItem} />;
}

export function StreamSphereShell({
  children,
  searchableVideos = [],
}: StreamSphereShellProps) {
  const sidebarId = useId();
  const router = useRouter();
  const { state } = useUserLibrary();

  const [searchDraft, setSearchDraft] = useState<string | null>(null);
  const [activeNav, setActiveNav] = useState<NavItemId>("home");
  const [isDesktopCollapsed, setIsDesktopCollapsed] = useState(false);
  const [isMobileDrawerOpen, setIsMobileDrawerOpen] = useState(false);

  const isDesktopViewport = useSyncExternalStore(
    subscribeToDesktopViewport,
    getDesktopViewportSnapshot,
    getDesktopViewportServerSnapshot,
  );

  useEffect(() => {
    const mediaQuery = window.matchMedia(DESKTOP_MEDIA_QUERY);

    function handleViewportChange(event: MediaQueryListEvent) {
      if (event.matches) {
        setIsMobileDrawerOpen(false);
      }
    }

    mediaQuery.addEventListener("change", handleViewportChange);
    return () => {
      mediaQuery.removeEventListener("change", handleViewportChange);
    };
  }, []);

  const handleToggleSidebar = useCallback(() => {
    if (window.matchMedia(DESKTOP_MEDIA_QUERY).matches) {
      setIsDesktopCollapsed((prev) => !prev);
    } else {
      setIsMobileDrawerOpen((prev) => !prev);
    }
  }, []);

  const handleCloseMobileDrawer = useCallback(() => {
    setIsMobileDrawerOpen(false);
  }, []);

  const handleSearchChange = useCallback((value: string) => {
    setSearchDraft(value);
  }, []);

  const handleSearchSubmit = useCallback(
    (value: string) => {
      const trimmed = value.trim();
      setSearchDraft(null);
      if (trimmed.length > 0) {
        router.push(`/search?q=${encodeURIComponent(trimmed)}`);
      } else {
        router.push("/search");
      }
    },
    [router],
  );

  const handleClearSearch = useCallback(() => {
    setSearchDraft("");
    if (window.location.pathname === "/search") {
      router.push("/search");
    }
  }, [router]);

  const handleSelectSuggestion = useCallback(
    (video: Video) => {
      setSearchDraft(null);
      router.push(`/watch/${video.id}`);
    },
    [router],
  );

  const handleSelectNav = useCallback(
    (item: NavItemId) => {
      setActiveNav(item);
      setSearchDraft(null);
      if (item === "shorts" && window.location.pathname !== "/") {
        router.push("/");
      }
    },
    [router],
  );

  const resetFeedFilters = useCallback(() => {
    setSearchDraft(null);
    setActiveNav("home");
    setIsMobileDrawerOpen(false);
  }, []);

  const fallbackSuggestions = useMemo(
    () => getRankedSuggestions(searchDraft ?? "", searchableVideos),
    [searchDraft, searchableVideos],
  );

  const contextValue = useMemo<StreamSphereLayoutContextValue>(
    () => ({
      searchQuery: searchDraft ?? "",
      setSearchQuery: (query: string) => setSearchDraft(query),
      activeNav,
      setActiveNav,
      resetFeedFilters,
    }),
    [searchDraft, activeNav, resetFeedFilters],
  );

  const isSidebarExpanded = isDesktopViewport
    ? !isDesktopCollapsed
    : isMobileDrawerOpen;

  return (
    <StreamSphereLayoutContext.Provider value={contextValue}>
      <div id="top" className="flex min-h-dvh flex-col bg-surface-base">
        <a
          href="#main-content"
          className="sr-only focus:not-sr-only focus:fixed focus:top-3 focus:left-3 focus:z-50 focus:rounded-lg focus:bg-accent-primary focus:px-4 focus:py-2 focus:text-sm focus:font-semibold focus:text-white"
        >
          Skip to main content
        </a>

        <Suspense
          fallback={
            <TopNavbar
              searchQuery={searchDraft ?? ""}
              suggestions={fallbackSuggestions}
              onSearchChange={handleSearchChange}
              onSearchSubmit={handleSearchSubmit}
              onClearSearch={handleClearSearch}
              onSelectSuggestion={handleSelectSuggestion}
              onToggleSidebar={handleToggleSidebar}
              isSidebarExpanded={isSidebarExpanded}
              sidebarId={sidebarId}
              onLogoClick={resetFeedFilters}
              userProfile={state.profile}
            />
          }
        >
          <SearchAwareNavbar
            searchDraft={searchDraft}
            searchableVideos={searchableVideos}
            onSearchChange={handleSearchChange}
            onSearchSubmit={handleSearchSubmit}
            onClearSearch={handleClearSearch}
            onSelectSuggestion={handleSelectSuggestion}
            onToggleSidebar={handleToggleSidebar}
            isSidebarExpanded={isSidebarExpanded}
            sidebarId={sidebarId}
            onLogoClick={resetFeedFilters}
            userProfile={state.profile}
          />
        </Suspense>

        <div className="flex flex-1">
          <Suspense
            fallback={
              <Sidebar
                id={sidebarId}
                activeItem={activeNav}
                onSelectItem={handleSelectNav}
                isDesktopCollapsed={isDesktopCollapsed}
                isMobileOpen={isMobileDrawerOpen}
                onCloseMobile={handleCloseMobileDrawer}
                userProfile={state.profile}
              />
            }
          >
            <RouteAwareSidebar
              id={sidebarId}
              homeSelection={activeNav}
              onSelectItem={handleSelectNav}
              isDesktopCollapsed={isDesktopCollapsed}
              isMobileOpen={isMobileDrawerOpen}
              onCloseMobile={handleCloseMobileDrawer}
              userProfile={state.profile}
            />
          </Suspense>

          <main
            id="main-content"
            tabIndex={-1}
            className="min-w-0 flex-1 px-4 py-5 outline-none sm:px-6 lg:px-8"
          >
            {children}
          </main>
        </div>
      </div>
    </StreamSphereLayoutContext.Provider>
  );
}
