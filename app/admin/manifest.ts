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
      { src: "/qorz-app-icon.svg", sizes: "192x192", type: "image/png", purpose: "any" },
      { src: "/qorz-app-icon.svg", sizes: "512x512", type: "image/png", purpose: "maskable" }
    ]
  };
}
