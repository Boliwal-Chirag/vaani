/** @type {import('tailwindcss').Config} */
export default {
  content: ["./index.html", "./src/**/*.{ts,tsx}"],
  theme: {
    extend: {
      colors: {
        // Paper, ink and leaf keep their names. Values were adjusted so every text pairing used in the app
        // clears WCAG AA (4.5:1) and input borders clear 3:1.
        cream: { DEFAULT: "#FBF6EC", deep: "#F2E9D6", line: "#DED0B0", edge: "#9C8D68" },
        ink: { DEFAULT: "#1C2A22", soft: "#4A584F", faint: "#66726A" },
        leaf: { DEFAULT: "#1F5F46", dark: "#16493A", light: "#E2EFE6" },
        saffron: { DEFAULT: "#EE9B22", dark: "#8A4F00", light: "#FFEFCF" },
        brick: { DEFAULT: "#B0301F", light: "#FBE5E0" },
        amber: { soft: "#FFF3D0", ink: "#7A4D00" },
      },
      fontFamily: {
        display: ["Bitter", "Georgia", "serif"],
        sans: ["Mukta", '"Noto Sans Devanagari"', "system-ui", "sans-serif"],
      },
      boxShadow: {
        slip: "0 1px 0 rgba(28,42,34,.04)",
        entry: "0 1px 0 #DED0B0, 0 14px 28px -18px rgba(28,42,34,.5)",
        nav: "0 -1px 0 #DED0B0",
      },
      keyframes: {
        pulseRing: {
          "0%": { transform: "scale(1)", opacity: ".5" },
          "100%": { transform: "scale(1.8)", opacity: "0" },
        },
        rise: {
          "0%": { transform: "translateY(6px)", opacity: "0" },
          "100%": { transform: "translateY(0)", opacity: "1" },
        },
        dot: { "0%,80%,100%": { opacity: ".25" }, "40%": { opacity: "1" } },
        sheet: { "0%": { transform: "translateY(100%)" }, "100%": { transform: "translateY(0)" } },
        countdown: { "0%": { width: "0%" }, "100%": { width: "100%" } },
        pop: { "0%": { transform: "scale(.96)", opacity: "0" }, "100%": { transform: "scale(1)", opacity: "1" } },
        // Voice states. Bars read --lo / --hi so each bar keeps its own height.
        wave: {
          "0%,100%": { transform: "scaleY(var(--lo, .2))" },
          "50%": { transform: "scaleY(var(--hi, 1))" },
        },
        sweep: {
          "0%,100%": { transform: "scaleY(var(--lo, .2))", opacity: ".35" },
          "40%": { transform: "scaleY(var(--hi, 1))", opacity: "1" },
        },
        // The "Saved" stamp: lands once, only after Confirm succeeds.
        stamp: {
          "0%": { transform: "rotate(-8deg) scale(1.7)", opacity: "0" },
          "60%": { transform: "rotate(-8deg) scale(.96)", opacity: "1" },
          "100%": { transform: "rotate(-8deg) scale(1)", opacity: "1" },
        },
      },
      animation: {
        pulseRing: "pulseRing 1.6s ease-out infinite",
        rise: "rise .22s ease-out both",
        dot: "dot 1.2s infinite",
        sheet: "sheet .25s ease-out both",
        pop: "pop .18s ease-out both",
        countdown: "countdown 1.5s linear both",
        wave: "wave .9s ease-in-out infinite",
        waveSlow: "wave 1.8s ease-in-out infinite",
        sweep: "sweep 1.3s ease-in-out infinite",
        stamp: "stamp .38s cubic-bezier(.2,.8,.3,1) both",
      },
    },
  },
  plugins: [],
};
