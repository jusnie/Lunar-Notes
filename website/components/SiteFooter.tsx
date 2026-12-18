import Link from 'next/link'
import { asset, iconSet, site } from '@/lib/site'
import styles from './SiteFooter.module.css'

export function SiteFooter() {
  return (
    <footer className={styles.footer}>
      <div className={`wrap ${styles.inner}`}>
        <div className={styles.colophon}>
          <div className={styles.brand}>
            <img
              src={asset('/lunar-notes-icon-64.webp')}
              srcSet={iconSet}
              sizes="44px"
              alt=""
              width={44}
              height={44}
              loading="lazy"
              className={styles.icon}
            />
            <span className={styles.name}>Lunar Notes</span>
          </div>
          <p className={styles.line}>Free and open source. No ads, no subscriptions, no tracking.</p>
          <p className={styles.line}>
            Owned and built by <a href={site.owner.url}>{site.owner.name}</a>.
          </p>
          <p className={styles.line}>
            Owl logo, the mark of Lunar Notes, designed by <a href={site.logoDesigner.url}>{site.logoDesigner.name}</a>.
          </p>
        </div>

        <nav className={styles.column} aria-label="The site">
          <p className="meta">The site</p>
          <ul>
            <li><Link href="/#features">Features</Link></li>
            <li><Link href="/#story">A note from the owner</Link></li>
            <li><Link href="/prototypes/">Prototypes</Link></li>
            <li><Link href="/benchmarks/">Benchmarks</Link></li>
            <li><Link href="/privacy/">Privacy Policy</Link></li>
            <li><Link href="/support/">Support</Link></li>
          </ul>
        </nav>

        <nav className={styles.column} aria-label="The project">
          <p className="meta">The project</p>
          <ul>
            <li><a href={site.repo}>Source code on GitHub</a></li>
            <li><a href={site.issues}>Report a problem</a></li>
            <li><a href={site.license}>MIT License</a></li>
          </ul>
        </nav>
      </div>

      <div className={`wrap ${styles.small}`}>
        <p>
          © {site.since} {site.owner.name}. Lunar Notes is released under the MIT License. Set in Libre
          Franklin, Fraunces, Archivo and Bricolage Grotesque, used under the <a href={site.fontLicenses}>SIL Open Font License</a>.
        </p>
        <p>
          Apple, iPad, iPadOS, iPhone, Apple Pencil, Mac, macOS, iCloud, Face ID, Touch ID, Spotlight, Siri, SwiftUI, SwiftData,
          PencilKit and App Store are trademarks of Apple Inc., registered in the U.S. and other countries and regions.
          Apple Intelligence is a trademark of Apple Inc.
        </p>
      </div>
    </footer>
  )
}
