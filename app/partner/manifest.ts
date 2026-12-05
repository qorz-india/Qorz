import type { MetadataRoute } from "next";

export default function manifest(): MetadataRoute.Manifest {
  return {
    id: "/partner",
    name: "QORZ Partner",
    short_name: "QORZ Partner",
    description: "QORZ Partner driver and service app — Version 2.0.0",
    start_url: "/partner",
    scope: "/partner",
    display: "standalone",
    orientation: "portrait",
    background_color: "#FFF4EC",
    theme_color: "#FF6A00",
    icons: [
      { src: "/qorz-app-icon.svg", sizes: "192x192", type: "image/svg+xml", purpose: "any" },
      { src: "/qorz-app-icon.svg", sizes: "512x512", type: "image/svg+xml", purpose: "maskable" }
    ]
  };
}
