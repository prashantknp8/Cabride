export default function Button({ children, className = '', type = 'button', ...props }) {
  return <button type={type} className={`rounded-xl bg-brand-dark px-5 py-3 font-semibold text-white hover:bg-brand-deep disabled:opacity-50 disabled:cursor-not-allowed ${className}`} {...props}>{children}</button>;
}
