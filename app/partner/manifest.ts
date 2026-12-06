import type { MetadataRoute } from "next";

export default function manifest(): MetadataRoute.Manifest {
  return {
    id: "/partner",
    name: "QORZ Partner",
    short_name: "QORZ Partner",
    description: "QORZ Partner driver and service app",
    start_url: "/partner",
    scope: "/partner",
    display: "standalone",
    orientation: "portrait",
    background_color: "#FFF4EC",
    theme_color: "#FF6B00",
    icons: [{ src: "/qorz-partner-app-icon.svg", sizes: "any", type: "image/svg+xml", purpose: "any" }]
  };
}
