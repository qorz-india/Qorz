import type { MetadataRoute } from "next";

export default function manifest(): MetadataRoute.Manifest {
  return {
    id: "/admin",
    name: "QORZ Admin",
    short_name: "QORZ Admin",
    description: "QORZ administration app",
    start_url: "/admin",
    scope: "/admin/",
    display: "standalone",
    orientation: "portrait",
    background_color: "#FFF4EC",
    theme_color: "#FF6A00",
    icons: [
      { src: "/yrel-hero-app-icon.png", sizes: "192x192", type: "image/png", purpose: "any" },
      { src: "/yrel-hero-app-icon.png", sizes: "512x512", type: "image/png", purpose: "maskable" }
    ]
  };
}
