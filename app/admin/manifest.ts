import type { MetadataRoute } from "next";

export default function manifest(): MetadataRoute.Manifest {
  return {
    id: "/admin",
    name: "QORZ Admin",
    short_name: "QORZ Admin",
    description: "QORZ administration app",
    start_url: "/admin",
    scope: "/admin",
    display: "standalone",
    orientation: "portrait",
    background_color: "#FFF8F0",
    theme_color: "#FF6B00",
    icons: [{ src: "/qorz_admin_app_icon_transparent.png", sizes: "any", type: "image/png", purpose: "any" }]
  };
}