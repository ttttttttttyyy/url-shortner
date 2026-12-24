import Overview from "./Overview";

// The admin layout waits for the signed-in user's role before rendering this page.
export const instant = false;
export const metadata = { title: "Platform overview · Shortly Admin" };

export default function Page() {
  return <Overview />;
}
