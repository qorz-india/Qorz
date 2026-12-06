import type { MetadataRoute } from "next";

export default function manifest(): MetadataRoute.Manifest {
  return {
    id: "/partner",
    name: "QORZ Hero",
    short_name: "QORZ Hero",
    description: "QORZ Hero driver and service app",
    start_url: "/partner",
    scope: "/partner",
    display: "standalone",
    orientation: "portrait",
    background_color: "#FFF8F0",
    theme_color: "#FF6B00",
    icons: [{ src: "/qorz_hero_icon.png", sizes: "any", type: "image/png", purpose: "any" }]
  };
}
