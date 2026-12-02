import type { MetadataRoute } from "next";

export default function manifest(): MetadataRoute.Manifest {
  return {
    id: "/partner",
    name: "YREL Partner",
    short_name: "YREL Partner",
    description: "YREL Partner driver and service app",
    start_url: "/partner",
    scope: "/partner/",
    display: "standalone",
    orientation: "portrait",
    background_color: "#FFF4EC",
    theme_color: "#FF6A00",
    icons: [
      { src: "/YREL_Partner_App_Icon_New.png", sizes: "192x192", type: "image/png", purpose: "any" },
      { src: "/YREL_Partner_App_Icon_New.png", sizes: "512x512", type: "image/png", purpose: "maskable" }
    ]
  };
}
