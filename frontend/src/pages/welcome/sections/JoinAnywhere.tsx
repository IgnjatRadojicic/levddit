import { Section } from '@/pages/welcome/ui/Section'
import { LiveWord } from '@/pages/welcome/ui/hero/LiveWord'
import { ButtonRow } from '@/shared/ui/Button'
import type { ActionItem } from '@/shared/ui/types'

export interface JoinAnywhereProps {
  /** The fixed start of the statement: "Join us from". */
  lead: string
  /** The word at rest first ("anywhere."), then the places it turns through. */
  words: readonly [string, string, ...string[]]
  sub: string
  /** The offices, set small along the foot of the band. */
  places: readonly string[]
  register: ActionItem
}

/**
 * The brand band: one large statement whose last word slides through the offices out of a mask and
 * rests on "anywhere.", the Levi9 9 large and faint behind it, the offices and the one action ruled
 * along its foot. Under reduced motion the word at rest stands.
 */
export function JoinAnywhere({ lead, words, sub, places, register }: JoinAnywhereProps) {
  return (
    <Section
      id="anywhere"
      contentSized
      ground="brand"
      className="group/anywhere py-12 sm:py-16 overflow-hidden isolate"
      wrapClassName="static"
    >
      <svg
        aria-hidden="true"
        focusable="false"
        viewBox="-214.5 -113.1 542.1 542.1"
        fill="currentColor"
        className="pointer-events-none absolute -right-[8vw] -bottom-[18vh] -z-1 aspect-square w-[min(68vw,980px)] text-white opacity-[0.09] max-md:-right-[40vw] max-md:-bottom-[6vh] max-md:w-[110vw]"
      >
        <path d="M 18.914 117.092 C 18.845 141.941 38.945 162.196 63.845 162.196 C 88.605 162.196 108.844 142.15 108.914 117.37 L 18.914 117.092 Z" />
        <path
          d="M 18.914 117.948 C 18.845 93.099 38.945 72.844 63.844 72.844 C 88.605 72.844 108.844 92.891 108.914 117.67 L 18.914 117.948 Z"
          className="motion-safe:transition-[d] motion-safe:duration-100 motion-safe:group-hover/anywhere:[d:path('M_18.914_117.948_C_21.841_113.305_41.062_130.957_64.54_121.375_C_87.465_112.019_107.946_121.057_108.914_117.67_L_18.914_117.948_Z')]"
        />
        <path d="M 51.434 102.323 C 51.456 94.426 45.067 87.988 37.154 87.988 C 29.284 87.988 22.852 94.359 22.83 102.235 L 51.434 102.323 Z" />
        <path d="M 104.606 102.323 C 104.628 94.426 98.24 87.988 90.326 87.988 C 82.457 87.988 76.024 94.359 76.002 102.235 L 104.606 102.323 Z" />
        <path d="M 25.561 360.166 C 26.099 359.28 26.435 358.735 26.838 358.189 C 62.995 303.942 99.353 249.763 135.308 195.311 C 146.397 178.478 155.537 160.487 160.443 140.655 C 171.935 94.313 151.907 49.47 109.77 27.798 C 82.148 13.623 53.183 10.284 23.814 21.12 C -12.813 34.681 -35.73 61.329 -42.988 100.31 C -53.069 154.626 -18.659 205.806 34.567 217.255 C 35.373 217.46 36.18 217.596 37.255 217.869 C 36.919 218.482 36.717 218.959 36.449 219.368 C 25.763 236.406 15.077 253.511 4.459 270.617 C 3.854 271.639 3.316 271.843 2.174 271.503 C -51.321 253.988 -90.704 210.713 -103.002 156.057 C -106.631 139.905 -107.908 123.481 -106.564 106.989 C -103.607 69.507 -89.427 36.862 -64.292 9.262 C -40.098 -17.317 -10.393 -34.354 24.688 -41.51 C 51.503 -46.962 78.049 -45.463 104.393 -38.375 C 133.224 -30.606 158.83 -16.704 180.402 4.423 C 203.521 27.049 218.038 54.377 223.616 86.544 C 225.632 98.198 226.438 109.988 225.565 121.846 C 224.624 135.203 221.196 147.947 216.425 160.418 C 210.04 177.115 201.774 192.79 192.567 207.987 C 165.752 251.944 138.87 295.9 112.055 339.925 C 110.509 342.447 109.098 345.036 107.35 347.354 C 101.1 355.872 92.7 360.098 82.215 360.166 C 72.336 360.234 62.524 360.166 52.645 360.166 C 44.379 360.166 36.045 360.166 27.779 360.166 C 27.174 360.166 26.569 360.166 25.561 360.166 Z" />
      </svg>
      <div className="grid">
        <h2 className="text-[clamp(44px,13vw,72px)] leading-[0.98] tracking-[-0.045em] text-white md:text-[clamp(56px,9.2vw,148px)] [&_.ly-word>span]:bg-none [&_.ly-word>span]:text-white">
          <span className="block">{lead}</span>
          <LiveWord words={words} />
        </h2>
        <p className="mt-7 max-w-[46ch] text-[clamp(17px,1.4vw,20px)] leading-normal text-[rgb(255_255_255/0.82)]">{sub}</p>
        <div className="mt-12 flex items-center justify-between gap-6 border-t border-[rgb(255_255_255/0.22)] pt-6 max-md:flex-col max-md:items-stretch">
          <ul className="flex flex-wrap gap-x-7 gap-y-2 text-ui text-[rgb(255_255_255/0.82)]" aria-label="Offices">
            {places.map(p => (
              <li key={p} className="inline-flex items-center gap-2.5 before:size-1.5 before:rounded-full before:bg-white before:content-['']">{p}</li>
            ))}
          </ul>
          <ButtonRow primary={register} arrow size="hero" primaryClassName="shadow-[0_14px_30px_-12px_rgb(5_10_40/0.5)]" />
        </div>
      </div>
    </Section>
  )
}
