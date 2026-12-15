import { ApiError } from './api'

// Stable codes from the API, in French. Anything unknown falls back to the server's own message.
const MESSAGES = {
  INVALID_CREDENTIALS: 'Téléphone ou mot de passe incorrect.',
  ACCOUNT_TEMPORARILY_LOCKED: 'Compte temporairement bloqué après trop d’échecs. Réessayez plus tard.',
}

export function messageOf(error) {
  if (error instanceof ApiError) {
    if (MESSAGES[error.code]) return MESSAGES[error.code]
    if (error.status === 429) return 'Trop de tentatives. Patientez quelques minutes.'
    return error.message
  }
  return 'Connexion impossible. Vérifiez votre réseau.'
}