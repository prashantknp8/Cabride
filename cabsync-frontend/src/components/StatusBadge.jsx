const styles={active:'bg-emerald-50 text-emerald-800',pending:'bg-amber-50 text-amber-800',neutral:'bg-slate-100 text-slate-700'};
export default function StatusBadge({children,tone='neutral'}){return <span className={`inline-flex rounded-full px-3 py-1 text-xs font-semibold ${styles[tone]||styles.neutral}`}>{children}</span>}
