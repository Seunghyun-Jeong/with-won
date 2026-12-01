import type { NextConfig } from "next";

const nextConfig: NextConfig = {
  devIndicators: false,
  async rewrites() {
    const origin = process.env.EMPLOYEE_API_ORIGIN;
    return origin ? [{
      source: "/api/v1/:path*",
      destination: `${origin.replace(/\/$/, "")}/api/v1/:path*`,
    }] : [];
  },
};

export default nextConfig;
