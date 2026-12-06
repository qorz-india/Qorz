import type { MetadataRoute } from "next";

export default function manifest(): MetadataRoute.Manifest {
  return {
    id: "/partner",
    name: "QORZ Hero",
    short_name: "QORZ Hero",
    description: "QORZ Hero driver and service app — Version 2.0.0",
    start_url: "/partner",
    scope: "/partner",
    display: "standalone",
    orientation: "portrait",
    background_color: "#FFF4EC",
    theme_color: "#FF6A00",
    icons: [
      { src: "/qorz_hero_icon.png", sizes: "192x192", type: "image/png", purpose: "any" },
      { src: "/qorz_hero_icon.png", sizes: "512x512", type: "image/png", purpose: "maskable" }
    ]
  };
}
