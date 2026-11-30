import type { MetadataRoute } from "next";

export default function manifest(): MetadataRoute.Manifest {
  return {
    id: "/partner/",
    name: "YREL Partner App",
    short_name: "YREL Partner",
    description: "Driver and chauffeur partner app for YREL.",
    start_url: "/partner/",
    scope: "/partner/",
    display: "standalone",
    background_color: "#FFFCF8",
    theme_color: "#FF6B00",
    icons: [
      { src: "/partner-icon.svg", sizes: "any", type: "image/svg+xml", purpose: "any" }
    ],
  };
}
